package de.isuret.polos.aopi.dashboard;

import com.badlogic.gdx.utils.JsonReader;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class ReleaseCheckerTest {

    @Test
    void picksHighestStableTagAndLinksToItsReleasePage() {
        var releases = new JsonReader().parse("""
                [
                    {"tag_name":"v3.9.9"},
                    {"tag_name":"v4.0.0","prerelease":true},
                    {"tag_name":"v5.0.0","draft":true},
                    {"tag_name":"v3.10.0"},
                    {"tag_name":"nightly"},
                    {"tag_name":"v3.8.0"}
                ]
                """);
        var newest = ReleaseChecker.newest(releases, new ReleaseChecker.Release("3.2.0"));
        assertEquals("3.10.0", newest.version());
        assertEquals("https://github.com/isuretpolos/AetherOnePi/releases/tag/v3.10.0", newest.url());
    }

    @Test
    void keepsCurrentVersionForEqualOrOlderReleases() {
        var installed = new ReleaseChecker.Release("3.2.0");
        var releases = new JsonReader().parse("""
                [{"tag_name":"v3.2.0"}, {"tag_name":"v2.10.0"}]
                """);
        assertSame(installed, ReleaseChecker.newest(releases, installed));
    }
}
