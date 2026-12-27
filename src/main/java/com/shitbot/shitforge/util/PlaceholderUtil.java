package com.shitbot.shitforge.util;

import java.util.Map;

/**
 * Single-pass O(n) literal placeholder replacer for "{key}" tokens.
 */
public final class PlaceholderUtil {
    private PlaceholderUtil() {}

    public static String apply(String text, Map<String, String> values) {
        if (text == null || text.isEmpty()) return "";
        if (values == null || values.isEmpty()) return text;

        int open = text.indexOf('{');
        if (open < 0) return text;

        int len = text.length();
        StringBuilder sb = null;
        int cursor = 0;

        while (open >= 0 && open < len) {
            int close = text.indexOf('}', open + 1);
            if (close < 0) break;

            String key = text.substring(open + 1, close);
            if (values.containsKey(key)) {
                if (sb == null) sb = new StringBuilder(len + 16);
                sb.append(text, cursor, open);
                String replacement = values.get(key);
                if (replacement != null) sb.append(replacement);
                cursor = close + 1;
                open = text.indexOf('{', cursor);
            } else {
                open = text.indexOf('{', open + 1);
            }
        }

        if (sb == null) return text;
        return sb.append(text, cursor, len).toString();
    }
}
