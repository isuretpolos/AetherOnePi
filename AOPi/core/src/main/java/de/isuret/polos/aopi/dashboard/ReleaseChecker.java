package de.isuret.polos.aopi.dashboard;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Net;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import de.isuret.polos.aopi.ApplicationInfo;

import java.util.function.Consumer;
import java.util.regex.Pattern;

public final class ReleaseChecker {

    private static final String RELEASES = "https://api.github.com/repos/isuretpolos/AetherOnePi/releases";
    private static final Pattern TAG = Pattern.compile("v?[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}");
    private Net.HttpRequest request;
    private volatile boolean disposed;

    public record Release(String tag) {

        public String version() {
            return tag.startsWith("v") ? tag.substring(1) : tag;
        }

        public String url() {
            return "https://github.com/isuretpolos/AetherOnePi/releases/tag/" + tag;
        }

        private boolean newerThan(Release other) {
            String[] left = version().split("\\.");
            String[] right = other.version().split("\\.");
            for (int i = 0; i < left.length; i++) {
                int comparison = Integer.compare(Integer.parseInt(left[i]), Integer.parseInt(right[i]));
                if (comparison != 0) {
                    return comparison > 0;
                }
            }
            return false;
        }
    }

    static Release newest(JsonValue releases, Release current) {
        Release best = current;
        for (JsonValue release : releases) {
            String tag = release.getString("tag_name", "");
            if (release.getBoolean("draft", false) || release.getBoolean("prerelease", false)
                    || !TAG.matcher(tag).matches()) {
                continue;
            }
            Release candidate = new Release(tag);
            if (candidate.newerThan(best)) {
                best = candidate;
            }
        }
        return best;
    }

    public void refresh(Consumer<Release> onComplete) {
        if (!disposed && request == null && TAG.matcher(ApplicationInfo.VERSION).matches()) {
            fetchPage(1, new Release(ApplicationInfo.VERSION), onComplete);
        }
    }

    private void fetchPage(int page, Release best, Consumer<Release> onComplete) {
        request = new Net.HttpRequest(Net.HttpMethods.GET);
        request.setUrl(RELEASES + "?per_page=100&page=" + page);
        request.setHeader("User-Agent", "AetherOnePi/" + ApplicationInfo.VERSION);
        request.setTimeOut(5000);
        Gdx.net.sendHttpRequest(request, new Net.HttpResponseListener() {
            @Override
            public void handleHttpResponse(Net.HttpResponse response) {
                if (response.getStatus().getStatusCode() != 200) {
                    finish(null, false);
                    return;
                }
                try {
                    JsonValue releases = new JsonReader().parse(response.getResultAsString());
                    finish(newest(releases, best), releases.size == 100);
                } catch (RuntimeException exception) {
                    failed(exception);
                }
            }

            @Override
            public void failed(Throwable exception) {
                finish(null, false);
            }

            @Override
            public void cancelled() {
                finish(null, false);
            }

            private void finish(Release latest, boolean more) {
                Gdx.app.postRunnable(() -> {
                    request = null;
                    if (disposed || latest == null) {
                        return;
                    }
                    if (more) {
                        fetchPage(page + 1, latest, onComplete);
                    } else {
                        onComplete.accept(latest.tag().equals(ApplicationInfo.VERSION) ? null : latest);
                    }
                });
            }
        });
    }

    public void dispose() {
        disposed = true;
        if (request != null) {
            Gdx.net.cancelHttpRequest(request);
        }
    }
}
