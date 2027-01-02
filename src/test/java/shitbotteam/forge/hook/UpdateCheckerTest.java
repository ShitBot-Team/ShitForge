package shitbotteam.forge.hook;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class UpdateCheckerTest {

    @Test
    public void normalizeVersionStripsLeadingVOnlyBeforeDigits() {
        assertEquals("1.0.0", UpdateChecker.normalizeVersion("v1.0.0"));
        assertEquals("2.3.4", UpdateChecker.normalizeVersion(" V2.3.4 "));
        assertEquals("version-1", UpdateChecker.normalizeVersion("version-1"));
        assertEquals("", UpdateChecker.normalizeVersion(null));
    }

    @Test
    public void isNewerVersionHandlesNumericSegmentsAndPreReleases() {
        assertTrue(UpdateChecker.isNewerVersion("1.0.0", "v1.0.1"));
        assertTrue(UpdateChecker.isNewerVersion("1.2.0", "1.10.0"));
        assertTrue(UpdateChecker.isNewerVersion("1.0", "1.0.1"));
        assertTrue(UpdateChecker.isNewerVersion("1.0.0-SNAPSHOT", "1.0.0"));
        assertTrue(UpdateChecker.isNewerVersion("1.0.0-beta.1", "v1.0.0"));

        assertFalse(UpdateChecker.isNewerVersion("1.0.0", "v1.0.0"));
        assertFalse(UpdateChecker.isNewerVersion("1.0", "1.0.0"));
        assertFalse(UpdateChecker.isNewerVersion("1.1.0", "1.0.9"));
        assertFalse(UpdateChecker.isNewerVersion("1.0.0", "1.0.0-beta.1"));
        assertFalse(UpdateChecker.isNewerVersion("1.0.0", "invalid"));
    }

    @Test
    public void parseReleaseJsonDetectsUpdateUpToDateAndFallbacks() {
        String newerJson = "{\"url\":\"https://api.github.com/repos/ShitBot-Team/ShitForge/releases/1\","
                + "\"html_url\":\"https:\\/\\/github.com\\/ShitBot-Team\\/ShitForge\\/releases\\/tag\\/v1.2.0\","
                + "\"tag_name\":\"v1.2.0\","
                + "\"author\":{\"html_url\":\"https://github.com/example\"}}";
        UpdateChecker.UpdateStatus newer = UpdateChecker.parseReleaseJson(newerJson, "1.0.0");
        assertEquals(UpdateChecker.State.UPDATE_AVAILABLE, newer.getState());
        assertEquals("1.0.0", newer.getCurrentVersion());
        assertEquals("1.2.0", newer.getLatestVersion());
        assertEquals("https://github.com/ShitBot-Team/ShitForge/releases/tag/v1.2.0", newer.getDownloadUrl());

        String sameJson = "{\"tag_name\":\"v1.0.0\"}";
        UpdateChecker.UpdateStatus same = UpdateChecker.parseReleaseJson(sameJson, "1.0.0");
        assertEquals(UpdateChecker.State.UP_TO_DATE, same.getState());
        assertEquals(UpdateChecker.DEFAULT_RELEASE_URL, same.getDownloadUrl());

        String invalidUrlJson = "{\"tag_name\":\"v2.0.0\",\"html_url\":\"http://insecure.example\"}";
        UpdateChecker.UpdateStatus fallback = UpdateChecker.parseReleaseJson(invalidUrlJson, "1.0.0");
        assertEquals(UpdateChecker.State.UPDATE_AVAILABLE, fallback.getState());
        assertEquals(UpdateChecker.DEFAULT_RELEASE_URL, fallback.getDownloadUrl());

        assertEquals(UpdateChecker.State.FAILED, UpdateChecker.parseReleaseJson("", "1.0.0").getState());
        assertEquals(UpdateChecker.State.FAILED, UpdateChecker.parseReleaseJson("{\"name\":\"no tag\"}", "1.0.0").getState());
    }
}
