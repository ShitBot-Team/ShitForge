package com.shitbot.shitforge.util;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class PlaceholderUtilTest {

    @Test
    public void replacesSingleAndMultipleTokens() {
        Map<String, String> values = new HashMap<>();
        values.put("player", "Steve");
        values.put("amount", "8");
        assertEquals("Player Steve forged 8 items",
                PlaceholderUtil.apply("Player {player} forged {amount} items", values));
    }

    @Test
    public void preservesMissingKeysAndUnknownBraces() {
        Map<String, String> values = new HashMap<>();
        values.put("b", "X");

        assertEquals("{missing}", PlaceholderUtil.apply("{missing}", values));
        assertEquals("{missing}X", PlaceholderUtil.apply("{missing}{b}", values));
        assertEquals("{unclosed X", PlaceholderUtil.apply("{unclosed {b}", values));
        assertEquals("{a X}", PlaceholderUtil.apply("{a {b}}", values));
        assertEquals("{ }", PlaceholderUtil.apply("{ }", values));
        assertEquals("{}", PlaceholderUtil.apply("{}", values));
        assertEquals("only { open", PlaceholderUtil.apply("only { open", values));
        assertEquals("only } close", PlaceholderUtil.apply("only } close", values));
    }

    @Test
    public void handlesNullValuesInMapAsEmptyString() {
        Map<String, String> values = new HashMap<>();
        values.put("nullKey", null);
        values.put("name", "Alex");

        assertEquals("Hello [] Alex", PlaceholderUtil.apply("Hello [{nullKey}] {name}", values));
    }

    @Test
    public void handlesRepeatedAndAdjacentTokens() {
        Map<String, String> values = new HashMap<>();
        values.put("a", "1");
        values.put("b", "2");
        values.put("c", "3");

        assertEquals("1-1-1", PlaceholderUtil.apply("{a}-{a}-{a}", values));
        assertEquals("1231", PlaceholderUtil.apply("{a}{b}{c}{a}", values));
    }

    @Test
    public void doesNotDoubleExpandReplacementValues() {
        Map<String, String> values = new HashMap<>();
        values.put("first", "{second}");
        values.put("second", "WRONG");
        values.put("self", "{self}");

        assertEquals("{second} and WRONG and {self}",
                PlaceholderUtil.apply("{first} and {second} and {self}", values));
    }

    @Test
    public void fastPathAndEdgeCases() {
        Map<String, String> values = Collections.singletonMap("key", "value");

        assertEquals("", PlaceholderUtil.apply(null, values));
        assertEquals("", PlaceholderUtil.apply("", values));

        String withToken = "Hello {key}";
        assertSame(withToken, PlaceholderUtil.apply(withToken, null));
        assertSame(withToken, PlaceholderUtil.apply(withToken, Collections.<String, String>emptyMap()));

        String noBraces = "No placeholders here";
        assertSame(noBraces, PlaceholderUtil.apply(noBraces, values));

        String noMatches = "Unknown {other} brace";
        assertSame(noMatches, PlaceholderUtil.apply(noMatches, values));
    }
}
