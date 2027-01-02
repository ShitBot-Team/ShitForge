package shitbotteam.forge.util;

import shitbotteam.forge.compat.VersionUtil;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Color formatting helper supporting legacy '&' codes (1.7.10-26.4) and '&#RRGGBB' hex colors (1.16+).
 */
public final class ColorUtil {
    private static final String[] MATERIAL_NAMES = buildMaterialNames();
    private static final char SECTION = '\u00a7';

    private ColorUtil() {}

    public static String color(String text) {
        if (text == null || text.isEmpty()) return "";
        if (text.indexOf('&') < 0) return text;
        String translated = translateHex(text);
        return ChatColor.translateAlternateColorCodes('&', translated);
    }

    public static List<String> color(List<String> lines) {
        if (lines == null || lines.isEmpty()) return Collections.emptyList();
        List<String> out = new ArrayList<>(lines.size());
        for (String line : lines) out.add(color(line));
        return out;
    }

    public static String plainItemName(ItemStack stack) {
        return plainItemName(stack, "");
    }

    public static String plainItemName(ItemStack stack, String unknownFallback) {
        if (stack == null) return unknownFallback == null ? "" : unknownFallback;
        ItemMeta meta = stack.getItemMeta();
        if (meta != null && meta.hasDisplayName()) return meta.getDisplayName();
        Material type = stack.getType();
        if (type == null) return unknownFallback == null ? "" : unknownFallback;
        int ordinal = type.ordinal();
        return ordinal >= 0 && ordinal < MATERIAL_NAMES.length ? MATERIAL_NAMES[ordinal] : formatMaterialName(type.name());
    }

    static String translateHex(String input) {
        return translateHex(input, VersionUtil.hasHexColors());
    }

    static String translateHex(String input, boolean hexSupported) {
        int first = input.indexOf("&#");
        if (first < 0) return input;

        int len = input.length();
        StringBuilder sb = new StringBuilder(len + 16);
        int cursor = 0;
        while (cursor < len) {
            int at = input.indexOf("&#", cursor);
            if (at < 0 || at + 8 > len) {
                sb.append(input, cursor, len);
                break;
            }
            if (!isHexSix(input, at + 2)) {
                sb.append(input, cursor, at + 2);
                cursor = at + 2;
                continue;
            }
            sb.append(input, cursor, at);
            if (hexSupported) {
                sb.append(SECTION).append('x');
                for (int i = 2; i < 8; i++) {
                    sb.append(SECTION).append(Character.toLowerCase(input.charAt(at + i)));
                }
            }
            cursor = at + 8;
        }
        return sb.toString();
    }

    private static boolean isHexSix(String s, int start) {
        for (int i = 0; i < 6; i++) {
            char c = s.charAt(start + i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex) return false;
        }
        return true;
    }

    private static String[] buildMaterialNames() {
        Material[] values = Material.values();
        String[] names = new String[values.length];
        for (Material material : values) names[material.ordinal()] = formatMaterialName(material.name());
        return names;
    }

    private static String formatMaterialName(String name) {
        String raw = name.toLowerCase(Locale.ROOT).replace('_', ' ');
        StringBuilder sb = new StringBuilder(raw.length());
        boolean upper = true;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == ' ') {
                sb.append(c);
                upper = true;
            } else {
                sb.append(upper ? Character.toUpperCase(c) : c);
                upper = false;
            }
        }
        return sb.toString();
    }
}
