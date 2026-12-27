package com.shitbot.shitforge.forge;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ForgeResult {
    private final boolean success;
    private final String messageKey;
    private final Map<String, String> placeholders;

    private ForgeResult(boolean success, String messageKey, Map<String, String> placeholders) {
        this.success = success;
        this.messageKey = messageKey;
        this.placeholders = (placeholders == null || placeholders.isEmpty())
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(placeholders));
    }

    public static ForgeResult ok(String key, Map<String, String> placeholders) {
        return new ForgeResult(true, key, placeholders);
    }

    public static ForgeResult fail(String key, Map<String, String> placeholders) {
        return new ForgeResult(false, key, placeholders);
    }

    public static ForgeResult fail(String key) {
        return new ForgeResult(false, key, Collections.emptyMap());
    }

    public boolean isSuccess() { return success; }
    public String getMessageKey() { return messageKey; }
    public Map<String, String> getPlaceholders() { return placeholders; }
}
