package de.isuret.polos.aopi.broadcast;

import com.badlogic.gdx.utils.JsonReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class BroadcastServiceTest {

    @TempDir
    Path directory;

    @Test
    void dialBroadcastDoesNotStartUnrelatedPendingRates() {
        AtomicLong time = new AtomicLong();
        BroadcastService service = new BroadcastService(time::get);
        var waiting = new BroadcastService.Request("Waiting", 30, 1);
        var dial = new BroadcastService.Request("1.2 3.4", 5, 2);
        service.enqueue(List.of(waiting));
        service.broadcastNow(dial);
        assertEquals(dial, service.current());
        assertEquals(1, service.active().size());
        time.set(5_000_000_000L);
        service.update();
        assertFalse(service.isRunning());
        assertEquals(List.of(waiting), service.queued());
        service.start();
        assertEquals(waiting, service.current());
    }

    @Test
    void powerSwitchRotatesInOrderUntilManualStop() {
        AtomicLong time = new AtomicLong();
        BroadcastService service = new BroadcastService(time::get);
        service.setPowerSwitch(true);
        service.setSingleRate(true);
        var first = new BroadcastService.Request("First", 1, 1);
        var second = new BroadcastService.Request("Second", 1, 2);
        service.enqueue(List.of(first, second));
        service.start();
        for (int cycle = 0; cycle < 3; cycle++) {
            time.addAndGet(1_000_000_000L);
            service.update();
            assertEquals(second, service.current());
            assertEquals(List.of(first), service.queued());
            time.addAndGet(1_000_000_000L);
            service.update();
            assertEquals(first, service.current());
            assertEquals(List.of(second), service.queued());
        }
        service.stopCurrent();
        assertEquals(second, service.current());
        assertTrue(service.queued().isEmpty());
        service.stopAll();
        service.update();
        assertFalse(service.isRunning());
        assertTrue(service.queued().isEmpty());
    }

    @Test
    void powerSwitchRestartsOriginalDurationAfterDeltaRounds() {
        AtomicLong time = new AtomicLong();
        BroadcastService service = new BroadcastService(time::get);
        service.setPowerSwitch(true);
        var rate = new BroadcastService.Request("Rate", 5, 3, 800);
        service.enqueue(List.of(rate));
        service.start();
        time.set(5_000_000_000L);
        service.update(() -> CompletableFuture.completedFuture(700));
        assertEquals(20, service.current().seconds());
        assertTrue(service.queued().isEmpty());
        time.set(25_000_000_000L);
        service.update(() -> CompletableFuture.completedFuture(801));
        assertEquals(rate, service.current());
        assertEquals(0, service.elapsedSeconds());
        assertEquals(25, service.reports().getFirst().seconds());
        service.setPowerSwitch(false);
        time.set(30_000_000_000L);
        service.update(() -> CompletableFuture.completedFuture(900));
        assertFalse(service.isRunning());
    }

    @Test
    void oneTargetReadingEveryTenSecondsAcrossParallelRates() {
        AtomicLong time = new AtomicLong();
        BroadcastService service = new BroadcastService(time::get);
        service.enqueue(List.of(new BroadcastService.Request("First", 60, 1, 778),
                new BroadcastService.Request("Second", 60, 1, 778)));
        service.start();
        assertEquals(778, service.updateTargetGv(true, () -> fail("Immediate check")));
        time.set(9_999_999_999L);
        assertEquals(778, service.updateTargetGv(true, () -> fail("Early check")));
        time.incrementAndGet();
        assertEquals(910, service.updateTargetGv(true, () -> CompletableFuture.completedFuture(910)));
        assertEquals(910, service.updateTargetGv(true, () -> fail("Duplicate check")));
        assertTrue(service.active().stream().allMatch(unit -> unit.request().targetGv() == 778));
        time.set(20_000_000_000L);
        assertEquals(450, service.updateTargetGv(true, () -> CompletableFuture.completedFuture(450)));
        assertNull(service.updateTargetGv(false, () -> fail("Disabled check")));
        time.set(40_000_000_000L);
        assertEquals(778, service.updateTargetGv(true, () -> fail("Check on re-enable")));
        time.set(50_000_000_000L);
        var pending = new CompletableFuture<Integer>();
        service.updateTargetGv(true, () -> pending);
        service.stopAll();
        assertTrue(pending.isCancelled());
        assertNull(service.updateTargetGv(true, () -> fail("Stopped check")));
    }

    @Test
    void repeatsOnlyUntilStrictlyAboveOriginalTargetAndReportsTotalDuration() {
        AtomicLong time = new AtomicLong();
        BroadcastService service = new BroadcastService(time::get);
        service.enqueue(List.of(new BroadcastService.Request("Rate", 60, 1, 900)));
        service.start(5, 3);
        time.set(4_999_999_999L);
        service.update(() -> fail("Checked before the initial duration elapsed"));
        time.set(5_000_000_000L);
        for (int gv : List.of(899, 900)) {
            service.update(() -> CompletableFuture.completedFuture(gv));
            assertEquals(20, service.current().seconds());
            assertEquals(900, service.current().targetGv());
            assertEquals(3, service.current().intensity());
            assertTrue(service.reports().isEmpty());
            time.addAndGet(19_999_999_999L);
            service.update(() -> fail("Checked before 20 seconds elapsed"));
            time.incrementAndGet();
        }
        service.update(() -> CompletableFuture.completedFuture(901));
        assertFalse(service.isRunning());
        assertEquals(1, service.reports().size());
        assertEquals(45, service.reports().getFirst().elapsedSeconds());
        assertEquals(45, service.reports().getFirst().seconds());
        assertEquals("Completed", service.reports().getFirst().outcome());
    }

    @Test
    void parallelRatesKeepIndependentTargetsAndStopCancelsPendingCheck() {
        AtomicLong time = new AtomicLong();
        BroadcastService service = new BroadcastService(time::get);
        service.enqueue(List.of(new BroadcastService.Request("Same", 1, 1, 400),
                new BroadcastService.Request("Same", 1, 1, 800),
                new BroadcastService.Request("No target", 1, 1)));
        service.start();
        time.set(1_000_000_000L);
        service.update(() -> CompletableFuture.completedFuture(600));
        assertEquals(2, service.reports().size());
        assertEquals(800, service.current().targetGv());
        time.addAndGet(20_000_000_000L);
        CompletableFuture<Integer> pending = new CompletableFuture<>();
        service.update(() -> pending);
        service.update(() -> fail("Duplicate check"));
        service.stopCurrent();
        assertTrue(pending.isCancelled());
        assertFalse(service.isRunning());
        assertEquals("Stopped", service.reports().getLast().outcome());
    }

    @Test
    void disabledDeltaTimeKeepsNormalTimerEvenWithTarget() {
        AtomicLong time = new AtomicLong();
        BroadcastService service = new BroadcastService(time::get);
        service.enqueue(List.of(new BroadcastService.Request("Rate", 30, 1, 10)));
        service.start();
        time.set(30_000_000_000L);
        service.update();
        assertFalse(service.isRunning());
        assertEquals(30, service.reports().getFirst().seconds());
    }

    @Test
    void startUsesUpdatedControlsAndCompletesAfterTwentySeconds() {
        AtomicLong time = new AtomicLong();
        BroadcastService service = new BroadcastService(time::get);
        service.enqueue(List.of(new BroadcastService.Request("Rate", 60, 1),
                new BroadcastService.Request("Rate", 60, 1)));
        service.start(20, 3);
        assertEquals(2, service.active().size());
        assertTrue(service.active().stream().allMatch(unit -> unit.request().seconds() == 20
                && unit.request().intensity() == 3));
        time.set(19_999_000_000L);
        service.update();
        assertEquals(2, service.active().size());
        time.set(20_000_000_000L);
        service.update();
        assertFalse(service.isRunning());
        assertEquals(2, service.reports().size());
        assertTrue(service.reports().stream().allMatch(report -> report.seconds() == 20
                && report.elapsedSeconds() == 20));
    }

    @Test
    void invalidStartParametersPreservePendingRequests() {
        BroadcastService service = new BroadcastService();
        var request = new BroadcastService.Request("Rate", 60, 1);
        service.enqueue(List.of(request));
        assertThrows(IllegalArgumentException.class, () -> service.start(0, 1));
        assertEquals(List.of(request), service.queued());
        assertFalse(service.isRunning());
    }

    @Test
    void originalParallelModeRunsEightSeparateUnitsAndRefillsSlots() {
        AtomicLong time = new AtomicLong();
        BroadcastService service = new BroadcastService(time::get);
        var requests = java.util.stream.IntStream.range(0, 10).mapToObj(index ->
                new BroadcastService.Request("Rate " + index, 5, 1)).toList();
        service.enqueue(requests);
        service.start();
        assertEquals(8, service.active().size());
        assertEquals(2, service.queued().size());
        service.stopCurrent();
        assertEquals(8, service.active().size());
        assertEquals("Rate 8", service.active().getLast().request().signature());
        assertEquals(1, service.reports().size());
        service.stopAll();
        assertTrue(service.active().isEmpty());
        assertTrue(service.queued().isEmpty());
        assertEquals(9, service.reports().size());
    }

    @Test
    void switchingToSingleRatePausesOthersAndPreservesTheirTimingAndTargets() {
        AtomicLong time = new AtomicLong();
        BroadcastService service = new BroadcastService(time::get);
        var first = new BroadcastService.Request("First", 5, 1, 800);
        var second = new BroadcastService.Request("Second", 10, 2, 700);
        var third = new BroadcastService.Request("Third", 15, 3, 600);
        service.enqueue(List.of(first, second, third));
        service.start();
        time.set(2_500_000_000L);
        service.setSingleRate(true);
        assertEquals(1, service.active().size());
        assertEquals(first, service.current());
        assertEquals(List.of(second, third), service.queued());

        time.set(5_000_000_000L);
        service.update(() -> CompletableFuture.completedFuture(750));
        assertEquals(1, service.active().size());
        assertEquals("First", service.current().signature());
        time.set(25_000_000_000L);
        service.update(() -> CompletableFuture.completedFuture(850));
        assertEquals(second, service.current());
        assertEquals(2.5, service.elapsedSeconds());
        assertEquals(List.of(third), service.queued());

        service.setSingleRate(false);
        service.update();
        assertEquals(2, service.active().size());
        assertEquals(2.5, service.elapsedSeconds(service.active().getLast()));
        time.set(32_500_000_000L);
        service.update(() -> CompletableFuture.completedFuture(750));
        assertEquals(third, service.current());
        assertEquals(2, service.reports().size());
    }

    @Test
    void jobsReceiveTheirFullDurationRegardlessOfFrameRate() {
        AtomicLong time = new AtomicLong();
        BroadcastService service = new BroadcastService(time::get);
        service.setSingleRate(true);
        var first = new BroadcastService.Request("First", 5, 1);
        var next = new BroadcastService.Request("Next", 10, 20);
        service.enqueue(List.of(first, next));
        service.start();
        time.set(4_999_000_000L);
        service.update();
        assertEquals(first, service.current());
        time.set(100_000_000_000L);
        service.update();
        assertEquals(next, service.current());
        assertEquals(0, service.elapsedSeconds());
        assertEquals("Completed", service.reports().getFirst().outcome());
        assertEquals(5, service.reports().getFirst().elapsedSeconds());
        time.addAndGet(10_000_000_000L);
        service.update();
        assertFalse(service.isRunning());
        assertEquals(2, service.reports().size());
    }

    @Test
    void stopRecordsPartialElapsedTimeAndRetainsPendingWork() {
        AtomicLong time = new AtomicLong();
        BroadcastService service = new BroadcastService(time::get);
        service.setSingleRate(true);
        service.enqueue(List.of(new BroadcastService.Request("One", 60, 1),
                new BroadcastService.Request("Two", 60, 1)));
        service.start();
        service.start();
        time.set(2_000_000_000L);
        service.stop();
        service.stop();
        assertEquals(1, service.reports().size());
        assertEquals("Stopped", service.reports().getFirst().outcome());
        assertEquals(2, service.reports().getFirst().elapsedSeconds());
        assertEquals(1, service.queued().size());
        service.start();
        assertEquals("Two", service.current().signature());
        service.clearQueue();
        assertTrue(service.isRunning());
    }

    @Test
    void validationAndQueueRemovalLeaveExistingRequestsIntact() {
        BroadcastService service = new BroadcastService();
        assertThrows(IllegalArgumentException.class, () -> new BroadcastService.Request(" ", 60, 1));
        assertThrows(IllegalArgumentException.class, () -> new BroadcastService.Request("Test", 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new BroadcastService.Request("Test", 60, 1001));
        var request = new BroadcastService.Request("Test", 60, 1);
        service.enqueue(List.of(request, request));
        assertThrows(IllegalArgumentException.class, () -> service.enqueue(java.util.Collections.nCopies(500, request)));
        assertEquals(2, service.queued().size());
        service.removeQueued(0);
        assertEquals(1, service.queued().size());
    }

    @Test
    void reportsPersistAsReadableIndependentDocuments() throws Exception {
        BroadcastService service = new BroadcastService();
        service.enqueue(List.of(new BroadcastService.Request("Signature ä", 60, 4)));
        service.start();
        service.stop();
        var report = service.reports().getFirst();
        new BroadcastHistory(directory).save(report);
        var json = new JsonReader().parse(Files.readString(directory.resolve("broadcasts/" + report.id() + ".json")));
        assertEquals("Signature ä", json.getString("signature"));
        assertEquals("Stopped", json.getString("outcome"));
        assertEquals(4, json.getInt("intensity"));
        assertTrue(report.asText().contains("Broadcast:"));
    }
}
