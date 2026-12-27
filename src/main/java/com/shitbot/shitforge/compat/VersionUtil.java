package com.shitbot.shitforge.compat;

import org.bukkit.Bukkit;

/**
 * Parses both classic (1.7.10 - 1.21.11) and year-based (26.1+) Bukkit version strings once.
 */
public final class VersionUtil {
    private static final int[] VERSION = detectRuntimeVersion();
    // Paper 1.20+ also bundles GlobalRegionScheduler; RegionizedServer is exclusive to Folia.
    private static final boolean FOLIA =
            ReflectUtil.findClass("io.papermc.paper.threadedregions.RegionizedServer") != null;

    private VersionUtil() {}

    public static int major() { return VERSION[0]; }
    public static int minor() { return VERSION[1]; }
    public static int patch() { return VERSION[2]; }

    public static boolean isAtLeast(int major, int minor) {
        return isAtLeast(major, minor, 0);
    }

    public static boolean isAtLeast(int major, int minor, int patch) {
        return compare(VERSION, major, minor, patch) >= 0;
    }

    public static int compare(int[] version, int major, int minor, int patch) {
        if (version[0] != major) return Integer.compare(version[0], major);
        if (version[1] != minor) return Integer.compare(version[1], minor);
        return Integer.compare(version[2], patch);
    }

    public static boolean isLegacyMaterials() { return !isAtLeast(1, 13, 0); }
    public static boolean hasStorageContents() { return isAtLeast(1, 9, 0); }
    public static boolean hasCustomModelData() { return isAtLeast(1, 14, 0); }
    public static boolean hasLegacyTitleLimit() { return !isAtLeast(1, 14, 0); }
    public static boolean hasHexColors() { return isAtLeast(1, 16, 0); }
    public static boolean isFolia() { return FOLIA; }

    public static String versionString() {
        return VERSION[2] > 0
                ? VERSION[0] + "." + VERSION[1] + "." + VERSION[2]
                : VERSION[0] + "." + VERSION[1];
    }

    public static int[] parse(String bukkitVersion) {
        if (bukkitVersion == null || bukkitVersion.isEmpty()) return new int[]{1, 8, 8};
        int[] parts = new int[]{0, 0, 0};
        int partIndex = 0;
        int i = 0;
        int len = bukkitVersion.length();
        while (i < len && partIndex < 3) {
            char c = bukkitVersion.charAt(i);
            if (c >= '0' && c <= '9') {
                int value = 0;
                while (i < len) {
                    char d = bukkitVersion.charAt(i);
                    if (d < '0' || d > '9') break;
                    value = value * 10 + (d - '0');
                    i++;
                }
                parts[partIndex++] = value;
                if (i < len && bukkitVersion.charAt(i) == '.') {
                    i++;
                    continue;
                }
                break;
            }
            if (partIndex > 0) break;
            i++;
        }
        return parts[0] == 0 ? new int[]{1, 8, 8} : parts;
    }

    private static int[] detectRuntimeVersion() {
        try {
            if (Bukkit.getServer() != null) {
                return parse(Bukkit.getBukkitVersion());
            }
        } catch (Throwable ignored) {
        }
        return new int[]{1, 8, 8};
    }
}
