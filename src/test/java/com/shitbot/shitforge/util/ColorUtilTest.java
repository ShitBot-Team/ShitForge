package com.shitbot.shitforge.util;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ColorUtilTest {
    private static final String S = "\u00a7";

    @Test
    public void colorTranslatesLegacyAmpersandCodes() {
        assertEquals(S + "aHello " + S + "lWorld" + S + "r!", ColorUtil.color("&aHello &lWorld&r!"));
        assertEquals(S + "0" + S + "9" + S + "f" + S + "k" + S + "m" + S + "n" + S + "o",
                ColorUtil.color("&0&9&f&k&m&n&o"));
        assertEquals("&zNotACode", ColorUtil.color("&zNotACode"));
    }

    @Test
    public void colorHandlesNullEmptyAndFastPathWithoutAmpersand() {
        assertEquals("", ColorUtil.color((String) null));
        assertEquals("", ColorUtil.color(""));

        String plain = "Plain text with no color codes";
        assertSame(plain, ColorUtil.color(plain));
    }

    @Test
    public void colorListTranslatesLinesAndHandlesEmptyOrNull() {
        assertTrue(ColorUtil.color((List<String>) null).isEmpty());
        assertTrue(ColorUtil.color(Collections.<String>emptyList()).isEmpty());

        List<String> input = Arrays.asList("&aFirst", "Second", null, "&cFourth");
        List<String> expected = Arrays.asList(S + "aFirst", "Second", "", S + "cFourth");
        assertEquals(expected, ColorUtil.color(input));
    }

    @Test
    public void translateHexConvertsWhenSupported() {
        assertEquals(S + "x" + S + "f" + S + "f" + S + "0" + S + "0" + S + "a" + S + "aHello",
                ColorUtil.translateHex("&#FF00AaHello", true));
        assertEquals("A" + S + "x" + S + "1" + S + "2" + S + "3" + S + "4" + S + "5" + S + "6"
                        + "B" + S + "x" + S + "a" + S + "b" + S + "c" + S + "d" + S + "e" + S + "fC",
                ColorUtil.translateHex("A&#123456B&#abcdefC", true));
        assertEquals(S + "x" + S + "1" + S + "2" + S + "3" + S + "4" + S + "5" + S + "6",
                ColorUtil.translateHex("&#123456", true));
        assertEquals(S + "x" + S + "1" + S + "2" + S + "3" + S + "4" + S + "5" + S + "67",
                ColorUtil.translateHex("&#1234567", true));
    }

    @Test
    public void translateHexStripsWhenUnsupported() {
        assertEquals("&lHello", ColorUtil.translateHex("&#FF00Aa&lHello", false));
        assertEquals("ABC", ColorUtil.translateHex("A&#123456B&#abcdefC", false));
        assertEquals("", ColorUtil.translateHex("&#123456", false));
        assertEquals("7", ColorUtil.translateHex("&#1234567", false));
    }

    @Test
    public void translateHexFastPathWhenNoHexPrefixPresent() {
        String input = "&aRegular legacy text";
        assertSame(input, ColorUtil.translateHex(input, true));
        assertSame(input, ColorUtil.translateHex(input, false));
    }

    @Test
    public void translateHexPreservesInvalidSequencesCleanly() {
        assertEquals("&#", ColorUtil.translateHex("&#", true));
        assertEquals("&#", ColorUtil.translateHex("&#", false));
        assertEquals("&#12345", ColorUtil.translateHex("&#12345", true));
        assertEquals("&#12345", ColorUtil.translateHex("&#12345", false));
        assertEquals("&#12345g", ColorUtil.translateHex("&#12345g", true));
        assertEquals("&#12345g", ColorUtil.translateHex("&#12345g", false));
        assertEquals("&#ZZZZZZ ok", ColorUtil.translateHex("&#ZZZZZZ ok", true));
        assertEquals("&#ZZZZZZ ok", ColorUtil.translateHex("&#ZZZZZZ ok", false));

        assertEquals("&#12345 " + S + "x" + S + "0" + S + "0" + S + "f" + S + "f" + S + "0" + S + "0",
                ColorUtil.translateHex("&#12345 &#00FF00", true));
        assertEquals("&#12345 ", ColorUtil.translateHex("&#12345 &#00FF00", false));

        assertEquals("&#" + S + "x" + S + "1" + S + "1" + S + "2" + S + "2" + S + "3" + S + "3",
                ColorUtil.translateHex("&#&#112233", true));
        assertEquals("&#", ColorUtil.translateHex("&#&#112233", false));
    }
}
