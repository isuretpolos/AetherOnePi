package de.isuret.polos.aopi.broadcast;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Render-thread queue driven by monotonic time, independent of frames and tab visibility. */
public class BroadcastService {

    public record Request(String signature, int seconds, int intensity, Integer targetGv) {
        public Request(String signature, int seconds, int intensity) {
            this(signature, seconds, intensity, null);
        }

        Request withTiming(int seconds, int intensity) {
            return new Request(signature, seconds, intensity, targetGv);
        }

        public Request {
            signature = signature.strip();
            if (signature.isEmpty() || signature.length() > 20000 || seconds < 1 || seconds > 86400
                    || intensity < 1 || intensity > 1000) {
                throw new IllegalArgumentException("Enter a signature, 1–86400 seconds, and intensity 1–1000.");
            }
        }
    }

    public record Report(String id, String signature, int seconds, int intensity, Instant started,
                         Instant ended, double elapsedSeconds, String outcome) {
        public String asText() {
            return "Broadcast: " + outcome + "\n" + signature + "\nStarted: " + started
                    + "\nEnded: " + ended + "\nDuration: " + seconds + " seconds | Elapsed: "
                    + Math.round(elapsedSeconds) + " seconds | Multiplier: " + intensity;
        }
    }

    private final LongSupplier clock;
    private final ArrayDeque<Pending> queue = new ArrayDeque<>();
    private final List<Report> reports = new ArrayList<>();
    private boolean running;
    private int heldQueueSize;
    private boolean powerSwitch;
    private final Map<String, Future<Integer>> checks = new HashMap<>();
    private static final long TARGET_INTERVAL = TimeUnit.SECONDS.toNanos(10);
    private Future<Integer> targetCheck;
    private long nextTargetCheck;
    private boolean monitoringTarget;
    private Integer liveTargetGv;

    public record Unit(String id, Request request, long startedNanos, Instant started, int previousSeconds,
                       Integer lastGv, Request originalRequest) {
        Unit repeat(long now, int gv) {
            return new Unit(id, request.withTiming(20, request.intensity()),
                    now, started, previousSeconds + request.seconds(), gv, originalRequest);
        }
    }

    private record Pending(Request request, Unit paused, long elapsedNanos) {
        Pending(Request request) {
            this(request, null, 0);
        }

        Unit start(long now) {
            if (paused == null) {
                return new Unit(UUID.randomUUID().toString(), request, now, Instant.now(), 0, null, request);
            }
            return new Unit(paused.id(), request, now - elapsedNanos, paused.started(),
                    paused.previousSeconds(), paused.lastGv(), paused.originalRequest());
        }
    }

    private final List<Unit> active = new ArrayList<>();
    private int concurrency = 8;
    private final java.util.Map<String, Integer> resonances = new java.util.LinkedHashMap<>();
    public record ResonanceEvent(Instant time, String signature) { }
    private final List<ResonanceEvent> resonanceEvents = new ArrayList<>();
    private final String protocolId = UUID.randomUUID().toString();

    public void setPowerSwitch(boolean enabled) {
        powerSwitch = enabled;
    }

    public void setSingleRate(boolean single) {
        concurrency = single ? 1 : 8;
        if (active.size() <= concurrency) {
            return;
        }
        long now = clock.getAsLong();
        // Move interrupted rates ahead of unstarted work, preserving their original order.
        while (active.size() > concurrency) {
            Unit unit = active.removeLast();
            queue.addFirst(new Pending(unit.request(), unit, now - unit.startedNanos()));
        }
    }

    public List<Unit> active() {
        return List.copyOf(active);
    }

    public double elapsedSeconds(Unit unit) {
        return Math.max(0, (clock.getAsLong() - unit.startedNanos()) / 1_000_000_000d);
    }

    public void resonate(String signature) {
        resonances.merge(signature, 1, Integer::sum);
        resonanceEvents.add(new ResonanceEvent(Instant.now(), signature));
    }

    public java.util.Map<String, Integer> resonances() {
        return java.util.Map.copyOf(resonances);
    }

    public List<ResonanceEvent> resonanceEvents() {
        return List.copyOf(resonanceEvents);
    }

    public String protocolId() {
        return protocolId;
    }

    public BroadcastService() {
        this(System::nanoTime);
    }

    public BroadcastService(LongSupplier clock) {
        this.clock = clock;
    }

    public void enqueue(List<Request> requests) {
        if (requests.isEmpty() || queue.size() + requests.size() > 500) {
            throw new IllegalArgumentException("Queue between 1 and 500 broadcasts.");
        }
        List.copyOf(requests).forEach(request -> queue.addLast(new Pending(request)));
        if (heldQueueSize > 0) {
            heldQueueSize += requests.size();
        }
    }

    /** A direct dial broadcast must not start an idle queue of unrelated rates. */
    public void broadcastNow(Request request) {
        if (active.size() >= concurrency && queue.size() >= 500) {
            throw new IllegalArgumentException("The broadcast queue is full.");
        }
        if (!running) {
            heldQueueSize = queue.size();
        }
        queue.addFirst(new Pending(request));
        running = true;
        fillSlots(clock.getAsLong());
    }

    public void start() {
        heldQueueSize = 0;
        if (!queue.isEmpty()) {
            running = true;
            fillSlots(clock.getAsLong());
        }
    }

    /** Apply the visible controls to pending rates; already running units retain their timing. */
    public void start(int seconds, int intensity) {
        List<Pending> pending = queue.stream()
                .map(item -> item.paused() == null ? new Pending(item.request().withTiming(seconds, intensity)) : item)
                .toList();
        queue.clear();
        queue.addAll(pending);
        start();
    }

    private void fillSlots(long now) {
        while (running && active.size() < concurrency && queue.size() > heldQueueSize) {
            active.add(queue.removeFirst().start(now));
        }
        running = !active.isEmpty();
        if (!running) {
            resetTargetMonitor();
        }
    }

    /** One live reading for the whole broadcast. Each rate keeps its original delta-time target. */
    public Integer updateTargetGv(boolean enabled, Supplier<Future<Integer>> checkVitality) {
        if (!enabled || !running) {
            resetTargetMonitor();
            return null;
        }
        long now = clock.getAsLong();
        if (!monitoringTarget) {
            monitoringTarget = true;
            liveTargetGv = current().targetGv();
            nextTargetCheck = now + TARGET_INTERVAL;
        }
        if (targetCheck == null && now - nextTargetCheck >= 0) {
            targetCheck = checkVitality.get();
            nextTargetCheck = now + TARGET_INTERVAL;
        }
        if (targetCheck != null && targetCheck.isDone()) {
            liveTargetGv = targetCheck.state() == Future.State.SUCCESS ? targetCheck.resultNow() : null;
            targetCheck = null;
        }
        return liveTargetGv;
    }

    private void resetTargetMonitor() {
        if (targetCheck != null) {
            targetCheck.cancel(true);
            targetCheck = null;
        }
        monitoringTarget = false;
        liveTargetGv = null;
    }

    public void update() {
        update(null);
    }

    public boolean checkingVitality(Unit unit) {
        return checks.containsKey(unit.id());
    }

    public void update(Supplier<Future<Integer>> checkVitality) {
        var units = active.listIterator();
        while (units.hasNext()) {
            Unit unit = units.next();
            Request request = unit.request();
            if (elapsedSeconds(unit) < request.seconds()) {
                continue;
            }
            if (checkVitality != null && request.targetGv() != null) {
                Future<Integer> check = checks.computeIfAbsent(unit.id(), ignored -> checkVitality.get());
                if (!check.isDone()) {
                    continue;
                }
                checks.remove(unit.id());
                if (check.state() != Future.State.SUCCESS) {
                    finish(unit, "GV check failed", request.seconds());
                    units.remove();
                    continue;
                }
                int gv = check.resultNow();
                if (gv <= request.targetGv()) {
                    units.set(unit.repeat(clock.getAsLong(), gv));
                    continue;
                }
            }
            finish(unit, "Completed", request.seconds());
            units.remove();
            if (powerSwitch) {
                if (heldQueueSize == 0) {
                    queue.addLast(new Pending(unit.originalRequest()));
                } else {
                    queue.addFirst(new Pending(unit.originalRequest()));
                }
            }
        }
        if (running) {
            fillSlots(clock.getAsLong());
        }
    }

    public void stop() {
        for (Unit unit : active) {
            finish(unit, "Stopped", Math.min(unit.request().seconds(), elapsedSeconds(unit)));
        }
        active.clear();
        running = false;
        resetTargetMonitor();
    }

    public void stopCurrent() {
        if (!active.isEmpty()) {
            stopRate(active.getFirst().id());
        }
    }

    public void stopRate(String id) {
        var units = active.iterator();
        while (units.hasNext()) {
            Unit unit = units.next();
            if (unit.id().equals(id)) {
                units.remove();
                finish(unit, "Stopped", Math.min(unit.request().seconds(), elapsedSeconds(unit)));
                fillSlots(clock.getAsLong());
                return;
            }
        }
    }

    public void stopAll() {
        stop();
        clearQueue();
    }

    private void finish(Unit unit, String outcome, double elapsed) {
        cancelCheck(unit);
        reports.add(new Report(UUID.randomUUID().toString(), unit.request().signature(),
                unit.previousSeconds() + unit.request().seconds(), unit.request().intensity(), unit.started(),
                Instant.now(), unit.previousSeconds() + elapsed, outcome));
        if (reports.size() > 200) {
            reports.removeFirst();
        }
    }

    private void cancelCheck(Unit unit) {
        Future<Integer> check = checks.remove(unit.id());
        if (check != null) {
            check.cancel(true);
        }
    }

    public double elapsedSeconds() {
        return active.isEmpty() ? 0 : elapsedSeconds(active.getFirst());
    }

    public Request current() {
        return active.isEmpty() ? null : active.getFirst().request();
    }

    public boolean isRunning() {
        return running;
    }

    public int queuedCount() {
        return queue.size();
    }

    public List<Request> queued() {
        return queue.stream().map(Pending::request).toList();
    }

    public void removeQueued(int index) {
        List<Pending> requests = new ArrayList<>(queue);
        Pending removed = requests.remove(index);
        if (index >= queue.size() - heldQueueSize) {
            heldQueueSize--;
        }
        if (removed.paused() != null) {
            cancelCheck(removed.paused());
        }
        queue.clear();
        queue.addAll(requests);
    }

    public void clearQueue() {
        heldQueueSize = 0;
        for (Pending item : queue) {
            if (item.paused() != null) {
                cancelCheck(item.paused());
            }
        }
        queue.clear();
    }

    public List<Report> reports() {
        return List.copyOf(reports);
    }
}
