package com.shitbot.shitforge.util;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SlotParserTest {

    @Test
    public void parsesSingleSlotsAndRanges() {
        assertEquals(Collections.singletonList(0), SlotParser.parse("0", 54));
        assertEquals(Arrays.asList(5, 1, 9), SlotParser.parse("5, 1, 9", 54));
        assertEquals(Arrays.asList(0, 1, 2, 3, 4), SlotParser.parse("0-4", 54));
        assertEquals(Arrays.asList(2, 3, 4, 10), SlotParser.parse(" 2 - 4 , 10 ", 54));
    }

    @Test
    public void parsesReversedRangesAscending() {
        assertEquals(Arrays.asList(0, 1, 2, 3, 4), SlotParser.parse("4-0", 54));
        assertEquals(Arrays.asList(10, 11, 12), SlotParser.parse("12-10", 54));
    }

    @Test
    public void deduplicatesWhilePreservingFirstSeenOrder() {
        assertEquals(Arrays.asList(5, 2, 1, 3), SlotParser.parse("5, 2, 5, 1-3, 2", 54));
        assertEquals(Arrays.asList(4, 2, 3, 1), SlotParser.parse("4, 4, 2-4, 1-2", 54));
    }

    @Test
    public void clampsRangesAndIgnoresOutOfBoundsSingleSlots() {
        assertEquals(Collections.singletonList(0), SlotParser.parse("-1, 0, 54", 54));
        assertEquals(Arrays.asList(50, 51, 52, 53), SlotParser.parse("50-60", 54));
        assertEquals(Arrays.asList(0, 1, 2), SlotParser.parse("0-2, 60-70", 54));
        assertTrue(SlotParser.parse("54, 55, 60-70, -5", 54).isEmpty());
    }

    @Test
    public void ignoresInvalidTokens() {
        assertEquals(Collections.singletonList(2),
                SlotParser.parse("abc, , 1-x, x-3, 1-, -, 2, 1-2-3, 3.5", 54));
        assertTrue(SlotParser.parse("invalid, foo-bar, , -", 54).isEmpty());
    }

    @Test
    public void handlesEmptyNullAndInvalidInventorySize() {
        assertTrue(SlotParser.parse(null, 54).isEmpty());
        assertTrue(SlotParser.parse("", 54).isEmpty());
        assertTrue(SlotParser.parse("   ", 54).isEmpty());
        assertTrue(SlotParser.parse("0-5", 0).isEmpty());
        assertTrue(SlotParser.parse("0-5", -1).isEmpty());
        assertTrue(SlotParser.parse("0-5", -54).isEmpty());
    }

    @Test(expected = UnsupportedOperationException.class)
    public void returnsUnmodifiableList() {
        List<Integer> slots = SlotParser.parse("0-3", 9);
        slots.add(4);
    }
}
