package com.shitbot.shitforge.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class SlotParser {
    private SlotParser() {}

    public static List<Integer> parse(String expression, int inventorySize) {
        if (expression == null || expression.trim().isEmpty() || inventorySize <= 0) {
            return Collections.emptyList();
        }
        Set<Integer> slots = new LinkedHashSet<>();
        for (String part : expression.split(",")) {
            String token = part.trim();
            if (token.isEmpty()) continue;
            try {
                int dash = token.indexOf('-');
                if (dash > 0 && dash < token.length() - 1) {
                    int a = Integer.parseInt(token.substring(0, dash).trim());
                    int b = Integer.parseInt(token.substring(dash + 1).trim());
                    int from = Math.max(0, Math.min(a, b));
                    int to = Math.min(inventorySize - 1, Math.max(a, b));
                    for (int i = from; i <= to; i++) slots.add(i);
                } else {
                    int slot = Integer.parseInt(token);
                    if (slot >= 0 && slot < inventorySize) slots.add(slot);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return slots.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(slots));
    }
}
