package shitbotteam.forge.compat;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class VersionUtilTest {

    @Test
    public void parseClassicAndYearBasedVersions() {
        assertArrayEquals(new int[]{1, 7, 10}, VersionUtil.parse("1.7.10-R0.1-SNAPSHOT"));
        assertArrayEquals(new int[]{1, 8, 8}, VersionUtil.parse("1.8.8-R0.1-SNAPSHOT"));
        assertArrayEquals(new int[]{1, 12, 2}, VersionUtil.parse("1.12.2-R0.1-SNAPSHOT"));
        assertArrayEquals(new int[]{1, 13, 0}, VersionUtil.parse("1.13-R0.1-SNAPSHOT"));
        assertArrayEquals(new int[]{1, 14, 4}, VersionUtil.parse("1.14.4-R0.1-SNAPSHOT"));
        assertArrayEquals(new int[]{1, 16, 5}, VersionUtil.parse("1.16.5-R0.1-SNAPSHOT"));
        assertArrayEquals(new int[]{1, 21, 11}, VersionUtil.parse("1.21.11-R0.1-SNAPSHOT"));
        assertArrayEquals(new int[]{26, 1, 0}, VersionUtil.parse("26.1-R0.1-SNAPSHOT"));
        assertArrayEquals(new int[]{26, 2, 1}, VersionUtil.parse("26.2.1.build.5-alpha"));
        assertArrayEquals(new int[]{26, 3, 0}, VersionUtil.parse("26.3-R0.1-SNAPSHOT"));
        assertArrayEquals(new int[]{26, 4, 0}, VersionUtil.parse("26.4-R0.1-SNAPSHOT"));
        assertArrayEquals(new int[]{26, 4, 1}, VersionUtil.parse("26.4.1.build.94-beta"));
    }

    @Test
    public void parsePartialVersions() {
        assertArrayEquals(new int[]{26, 0, 0}, VersionUtil.parse("26"));
        assertArrayEquals(new int[]{1, 20, 0}, VersionUtil.parse("1.20"));
        assertArrayEquals(new int[]{1, 20, 4}, VersionUtil.parse("v1.20.4"));
    }

    @Test
    public void parseInvalidAndEmptyStringsFallBackTo188() {
        int[] fallback = new int[]{1, 8, 8};
        assertArrayEquals(fallback, VersionUtil.parse(null));
        assertArrayEquals(fallback, VersionUtil.parse(""));
        assertArrayEquals(fallback, VersionUtil.parse("   "));
        assertArrayEquals(fallback, VersionUtil.parse("invalid"));
        assertArrayEquals(fallback, VersionUtil.parse("---"));
        assertArrayEquals(fallback, VersionUtil.parse("0.0.0"));
        assertArrayEquals(fallback, VersionUtil.parse("0.1.2-SNAPSHOT"));
    }

    @Test
    public void compareVersionsInAscendingOrder() {
        String[] ordered = new String[]{
                "1.7.10-R0.1-SNAPSHOT",
                "1.8.8-R0.1-SNAPSHOT",
                "1.12.2-R0.1-SNAPSHOT",
                "1.13-R0.1-SNAPSHOT",
                "1.14.4-R0.1-SNAPSHOT",
                "1.16.5-R0.1-SNAPSHOT",
                "1.21.11-R0.1-SNAPSHOT",
                "26.1-R0.1-SNAPSHOT",
                "26.2.1.build.5-alpha",
                "26.3-R0.1-SNAPSHOT",
                "26.4-R0.1-SNAPSHOT",
                "26.4.1.build.94-beta"
        };

        int[][] parsed = new int[ordered.length][];
        for (int i = 0; i < ordered.length; i++) {
            parsed[i] = VersionUtil.parse(ordered[i]);
        }

        for (int i = 0; i < parsed.length; i++) {
            assertEquals("Expected equal for " + ordered[i],
                    0, VersionUtil.compare(parsed[i], parsed[i][0], parsed[i][1], parsed[i][2]));
            for (int j = i + 1; j < parsed.length; j++) {
                assertTrue("Expected " + ordered[i] + " < " + ordered[j],
                        VersionUtil.compare(parsed[i], parsed[j][0], parsed[j][1], parsed[j][2]) < 0);
                assertTrue("Expected " + ordered[j] + " > " + ordered[i],
                        VersionUtil.compare(parsed[j], parsed[i][0], parsed[i][1], parsed[i][2]) > 0);
            }
        }
    }

    @Test
    public void compareHandlesMajorMinorAndPatchDifferences() {
        assertTrue(VersionUtil.compare(new int[]{1, 21, 11}, 26, 1, 0) < 0);
        assertTrue(VersionUtil.compare(new int[]{26, 1, 0}, 26, 2, 0) < 0);
        assertTrue(VersionUtil.compare(new int[]{26, 2, 1}, 26, 2, 0) > 0);
        assertTrue(VersionUtil.compare(new int[]{26, 3, 0}, 26, 4, 0) < 0);
        assertTrue(VersionUtil.compare(new int[]{26, 4, 1}, 26, 4, 0) > 0);
        assertEquals(0, VersionUtil.compare(new int[]{26, 4, 1}, 26, 4, 1));
        assertEquals(0, VersionUtil.compare(new int[]{26, 2, 1}, 26, 2, 1));
    }
}
