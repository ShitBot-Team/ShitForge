package com.shitbot.shitforge.compat;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cross-version Material and ItemMeta compatibility helper (MC 1.7.10 - 26.3).
 * Maps common legacy ID:data names (e.g. STAINED_GLASS_PANE:7) and modern flattened names
 * (e.g. GRAY_STAINED_GLASS_PANE) bidirectionally so a single YAML config works everywhere.
 */
public final class MaterialCompat {
    private static final String[] COLOR_NAMES = {
            "WHITE", "ORANGE", "MAGENTA", "LIGHT_BLUE",
            "YELLOW", "LIME", "PINK", "GRAY",
            "LIGHT_GRAY", "CYAN", "PURPLE", "BLUE",
            "BROWN", "GREEN", "RED", "BLACK"
    };

    private static final Map<String, Integer> COLOR_TO_DATA = buildColorToData();
    private static final Map<String, String> LEGACY_TO_MODERN_FIXED = buildLegacyToModernFixed();
    private static final Map<String, ResolvedMaterial> MODERN_TO_LEGACY_FIXED = buildModernToLegacyFixed();
    private static final Map<String, ResolvedMaterial> RESOLVE_CACHE = new ConcurrentHashMap<>();

    private static final Method MATCH_LEGACY =
            ReflectUtil.findMethod(Material.class, "matchMaterial", String.class, boolean.class);
    private static final Method SET_CUSTOM_MODEL_DATA =
            ReflectUtil.findMethod(ItemMeta.class, "setCustomModelData", Integer.class);
    private static final Class<?> DAMAGEABLE_CLASS =
            ReflectUtil.findClass("org.bukkit.inventory.meta.Damageable");
    private static final Method SET_DAMAGE =
            DAMAGEABLE_CLASS == null ? null : ReflectUtil.findMethod(DAMAGEABLE_CLASS, "setDamage", int.class);
    private static final Method GET_DAMAGE =
            DAMAGEABLE_CLASS == null ? null : ReflectUtil.findMethod(DAMAGEABLE_CLASS, "getDamage");

    private static final Material UNAVAILABLE_MATERIAL = resolveUnavailableMaterial();

    private MaterialCompat() {}

    public static Material unavailableMaterial() {
        return UNAVAILABLE_MATERIAL;
    }

    public static ResolvedMaterial resolve(String raw) {
        String key = raw == null ? "" : raw.trim();
        ResolvedMaterial cached = RESOLVE_CACHE.get(key);
        if (cached != null) return cached;
        ResolvedMaterial resolved = resolveUncached(key);
        ResolvedMaterial previous = RESOLVE_CACHE.putIfAbsent(key, resolved);
        return previous == null ? resolved : previous;
    }

    /**
     * Appends ":data" to a vanilla material name when no numeric suffix is already present,
     * allowing separate YAML "data:" fields to resolve to flattened 1.13+ materials.
     */
    public static String withLegacyData(String raw, int data) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        int colon = trimmed.lastIndexOf(':');
        if (colon > 0 && colon < trimmed.length() - 1 && parseShort(trimmed.substring(colon + 1)) != null) {
            return trimmed;
        }
        return trimmed + ":" + Math.max(0, Math.min(Short.MAX_VALUE, data));
    }

    @SuppressWarnings("deprecation")
    public static ItemStack createStack(ResolvedMaterial resolved, int amount) {
        if (resolved == null || resolved.material == null || resolved.material == Material.AIR) return null;
        ItemStack stack = new ItemStack(resolved.material, Math.max(1, amount));
        if (resolved.legacyData != null && VersionUtil.isLegacyMaterials()) {
            stack.setDurability(resolved.legacyData);
        }
        return stack;
    }

    @SuppressWarnings("deprecation")
    public static boolean matches(ItemStack stack, ResolvedMaterial expected) {
        if (stack == null || expected == null || expected.material == null || expected.material == Material.AIR) {
            return false;
        }
        if (stack.getType() != expected.material) return false;
        if (expected.legacyData == null || !VersionUtil.isLegacyMaterials()) return true;
        return stack.getDurability() == expected.legacyData;
    }

    @SuppressWarnings("deprecation")
    public static void applyDataOrDamage(ItemStack stack, int value) {
        int clamped = Math.max(0, Math.min(Short.MAX_VALUE, value));
        if (VersionUtil.isLegacyMaterials()) {
            stack.setDurability((short) clamped);
            return;
        }
        if (SET_DAMAGE == null || DAMAGEABLE_CLASS == null) return;
        ItemMeta meta = stack.getItemMeta();
        if (meta != null && DAMAGEABLE_CLASS.isInstance(meta)) {
            ReflectUtil.invoke(SET_DAMAGE, meta, clamped);
            stack.setItemMeta(meta);
        }
    }

    public static int getDamage(ItemStack stack) {
        if (stack == null) return 0;
        if (VersionUtil.isLegacyMaterials()) return readLegacyDurability(stack);
        if (GET_DAMAGE == null || DAMAGEABLE_CLASS == null) return 0;
        ItemMeta meta = stack.getItemMeta();
        if (meta != null && DAMAGEABLE_CLASS.isInstance(meta)) {
            Object val = ReflectUtil.invoke(GET_DAMAGE, meta);
            return val instanceof Number ? ((Number) val).intValue() : 0;
        }
        return 0;
    }

    @SuppressWarnings("deprecation")
    private static int readLegacyDurability(ItemStack stack) {
        return stack.getDurability();
    }

    public static void setCustomModelData(ItemMeta meta, Integer modelData) {
        if (meta == null || modelData == null || SET_CUSTOM_MODEL_DATA == null) return;
        ReflectUtil.invoke(SET_CUSTOM_MODEL_DATA, meta, modelData);
    }

    private static ResolvedMaterial resolveUncached(String raw) {
        if (raw.isEmpty()) return ResolvedMaterial.EMPTY;
        String id = raw;
        Short explicitData = null;

        int colon = id.lastIndexOf(':');
        if (colon > 0 && colon < id.length() - 1) {
            Short parsed = parseShort(id.substring(colon + 1));
            if (parsed != null) {
                explicitData = parsed;
                id = id.substring(0, colon);
            }
        }

        String upper = id.toUpperCase(Locale.ROOT);
        Material direct = matchDirect(upper);

        if (VersionUtil.isLegacyMaterials()) {
            if (direct != null) return new ResolvedMaterial(direct, explicitData);
            ResolvedMaterial legacy = mapModernToLegacy(upper);
            if (legacy != null) {
                return explicitData != null ? new ResolvedMaterial(legacy.material, explicitData) : legacy;
            }
            return ResolvedMaterial.EMPTY;
        }

        // Modern (1.13 - 26.3): prefer flattened colored/mapped material when legacy data is given.
        if (explicitData != null) {
            String flattened = mapLegacyToModern(upper, explicitData);
            if (flattened != null) {
                Material modern = matchDirect(flattened);
                if (modern != null) return new ResolvedMaterial(modern, null);
            }
        }
        if (direct != null) return new ResolvedMaterial(direct, null);

        String mapped = mapLegacyToModern(upper, explicitData == null ? 0 : explicitData);
        if (mapped != null) {
            Material modern = matchDirect(mapped);
            if (modern != null) return new ResolvedMaterial(modern, null);
        }

        if (MATCH_LEGACY != null) {
            Object legacyMatch = ReflectUtil.invoke(MATCH_LEGACY, null, upper, Boolean.TRUE);
            if (legacyMatch instanceof Material) {
                return new ResolvedMaterial((Material) legacyMatch, null);
            }
        }
        return ResolvedMaterial.EMPTY;
    }

    private static Material matchDirect(String upper) {
        Material matched = Material.matchMaterial(upper);
        if (matched != null) return matched;
        return Material.getMaterial(upper);
    }

    private static String mapLegacyToModern(String legacyName, int data) {
        String color = (data >= 0 && data < COLOR_NAMES.length) ? COLOR_NAMES[data] : null;
        if (color != null) {
            switch (legacyName) {
                case "STAINED_GLASS_PANE": return color + "_STAINED_GLASS_PANE";
                case "STAINED_GLASS": return color + "_STAINED_GLASS";
                case "WOOL": return color + "_WOOL";
                case "CARPET": return color + "_CARPET";
                case "STAINED_CLAY": return color + "_TERRACOTTA";
                case "CONCRETE": return color + "_CONCRETE";
                case "CONCRETE_POWDER": return color + "_CONCRETE_POWDER";
                case "BED": return color + "_BED";
                case "BANNER": return color + "_BANNER";
                default: break;
            }
        }
        return LEGACY_TO_MODERN_FIXED.get(legacyName + ":" + data) != null
                ? LEGACY_TO_MODERN_FIXED.get(legacyName + ":" + data)
                : LEGACY_TO_MODERN_FIXED.get(legacyName);
    }

    private static ResolvedMaterial mapModernToLegacy(String modernName) {
        String[] suffixes = {
                "_STAINED_GLASS_PANE:STAINED_GLASS_PANE",
                "_STAINED_GLASS:STAINED_GLASS",
                "_WOOL:WOOL",
                "_CARPET:CARPET",
                "_TERRACOTTA:STAINED_CLAY",
                "_CONCRETE:CONCRETE",
                "_CONCRETE_POWDER:CONCRETE_POWDER"
        };
        for (String entry : suffixes) {
            int sep = entry.indexOf(':');
            String modernSuffix = entry.substring(0, sep);
            if (!modernName.endsWith(modernSuffix)) continue;
            String colorPrefix = modernName.substring(0, modernName.length() - modernSuffix.length());
            Integer data = COLOR_TO_DATA.get(colorPrefix);
            if (data == null) continue;
            Material mat = matchDirect(entry.substring(sep + 1));
            if (mat != null) return new ResolvedMaterial(mat, data.shortValue());
        }
        return MODERN_TO_LEGACY_FIXED.get(modernName);
    }

    private static Material resolveUnavailableMaterial() {
        Material barrier = Material.getMaterial("BARRIER");
        if (barrier != null) return barrier;
        Material redstone = Material.getMaterial("REDSTONE_BLOCK");
        return redstone != null ? redstone : Material.BEDROCK;
    }

    private static Short parseShort(String value) {
        try {
            int parsed = Integer.parseInt(value);
            return (parsed >= 0 && parsed <= Short.MAX_VALUE) ? (short) parsed : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Map<String, Integer> buildColorToData() {
        Map<String, Integer> map = new HashMap<>(COLOR_NAMES.length * 2);
        for (int i = 0; i < COLOR_NAMES.length; i++) map.put(COLOR_NAMES[i], i);
        map.put("SILVER", 8);
        return map;
    }

    private static Map<String, String> buildLegacyToModernFixed() {
        Map<String, String> map = new HashMap<>();
        map.put("THIN_GLASS", "GLASS_PANE");
        map.put("IRON_FENCE", "IRON_BARS");
        map.put("WORKBENCH", "CRAFTING_TABLE");
        map.put("WATCH", "CLOCK");
        map.put("GOLD_INGOT", "GOLD_INGOT");
        map.put("EXP_BOTTLE", "EXPERIENCE_BOTTLE");
        map.put("NETHER_STAR", "NETHER_STAR");
        map.put("ENCHANTMENT_TABLE", "ENCHANTING_TABLE");
        map.put("ENDER_PORTAL_FRAME", "END_PORTAL_FRAME");
        map.put("COMMAND", "COMMAND_BLOCK");
        map.put("SULPHUR", "GUNPOWDER");
        map.put("SKULL_ITEM:3", "PLAYER_HEAD");
        map.put("SKULL_ITEM:0", "SKELETON_SKULL");
        map.put("SKULL_ITEM:1", "WITHER_SKELETON_SKULL");
        map.put("SKULL_ITEM:2", "ZOMBIE_HEAD");
        map.put("SKULL_ITEM:4", "CREEPER_HEAD");
        map.put("INK_SACK:0", "INK_SAC");
        map.put("INK_SACK:4", "LAPIS_LAZULI");
        map.put("INK_SACK:15", "BONE_MEAL");
        map.put("RAW_FISH", "COD");
        map.put("RAW_FISH:1", "SALMON");
        map.put("GOLD_SWORD", "GOLDEN_SWORD");
        map.put("GOLD_AXE", "GOLDEN_AXE");
        map.put("GOLD_PICKAXE", "GOLDEN_PICKAXE");
        map.put("GOLD_SPADE", "GOLDEN_SHOVEL");
        map.put("GOLD_HOE", "GOLDEN_HOE");
        map.put("GOLD_HELMET", "GOLDEN_HELMET");
        map.put("GOLD_CHESTPLATE", "GOLDEN_CHESTPLATE");
        map.put("GOLD_LEGGINGS", "GOLDEN_LEGGINGS");
        map.put("GOLD_BOOTS", "GOLDEN_BOOTS");
        map.put("WOOD_SWORD", "WOODEN_SWORD");
        map.put("WOOD_AXE", "WOODEN_AXE");
        map.put("WOOD_PICKAXE", "WOODEN_PICKAXE");
        map.put("WOOD_SPADE", "WOODEN_SHOVEL");
        map.put("DIAMOND_SPADE", "DIAMOND_SHOVEL");
        map.put("IRON_SPADE", "IRON_SHOVEL");
        map.put("STONE_SPADE", "STONE_SHOVEL");
        map.put("HARD_CLAY", "TERRACOTTA");
        map.put("LONG_GRASS:1", "SHORT_GRASS");
        map.put("SIGN", "OAK_SIGN");
        map.put("MELON", "MELON_SLICE");
        map.put("SPECKLED_MELON", "GLISTERING_MELON_SLICE");
        map.put("SMOOTH_BRICK", "STONE_BRICKS");
        map.put("YELLOW_FLOWER", "DANDELION");
        map.put("RED_ROSE", "POPPY");
        return map;
    }

    private static Map<String, ResolvedMaterial> buildModernToLegacyFixed() {
        Map<String, ResolvedMaterial> map = new HashMap<>();
        putLegacy(map, "GLASS_PANE", "THIN_GLASS", null);
        putLegacy(map, "IRON_BARS", "IRON_FENCE", null);
        putLegacy(map, "CRAFTING_TABLE", "WORKBENCH", null);
        putLegacy(map, "CLOCK", "WATCH", null);
        putLegacy(map, "EXPERIENCE_BOTTLE", "EXP_BOTTLE", null);
        putLegacy(map, "ENCHANTING_TABLE", "ENCHANTMENT_TABLE", null);
        putLegacy(map, "GUNPOWDER", "SULPHUR", null);
        putLegacy(map, "PLAYER_HEAD", "SKULL_ITEM", (short) 3);
        putLegacy(map, "SKELETON_SKULL", "SKULL_ITEM", (short) 0);
        putLegacy(map, "WITHER_SKELETON_SKULL", "SKULL_ITEM", (short) 1);
        putLegacy(map, "ZOMBIE_HEAD", "SKULL_ITEM", (short) 2);
        putLegacy(map, "CREEPER_HEAD", "SKULL_ITEM", (short) 4);
        putLegacy(map, "LAPIS_LAZULI", "INK_SACK", (short) 4);
        putLegacy(map, "BONE_MEAL", "INK_SACK", (short) 15);
        putLegacy(map, "INK_SAC", "INK_SACK", (short) 0);
        putLegacy(map, "COD", "RAW_FISH", (short) 0);
        putLegacy(map, "SALMON", "RAW_FISH", (short) 1);
        putLegacy(map, "GOLDEN_SWORD", "GOLD_SWORD", null);
        putLegacy(map, "GOLDEN_AXE", "GOLD_AXE", null);
        putLegacy(map, "GOLDEN_PICKAXE", "GOLD_PICKAXE", null);
        putLegacy(map, "GOLDEN_SHOVEL", "GOLD_SPADE", null);
        putLegacy(map, "GOLDEN_HOE", "GOLD_HOE", null);
        putLegacy(map, "GOLDEN_HELMET", "GOLD_HELMET", null);
        putLegacy(map, "GOLDEN_CHESTPLATE", "GOLD_CHESTPLATE", null);
        putLegacy(map, "GOLDEN_LEGGINGS", "GOLD_LEGGINGS", null);
        putLegacy(map, "GOLDEN_BOOTS", "GOLD_BOOTS", null);
        putLegacy(map, "WOODEN_SWORD", "WOOD_SWORD", null);
        putLegacy(map, "WOODEN_AXE", "WOOD_AXE", null);
        putLegacy(map, "WOODEN_PICKAXE", "WOOD_PICKAXE", null);
        putLegacy(map, "WOODEN_SHOVEL", "WOOD_SPADE", null);
        putLegacy(map, "DIAMOND_SHOVEL", "DIAMOND_SPADE", null);
        putLegacy(map, "IRON_SHOVEL", "IRON_SPADE", null);
        putLegacy(map, "STONE_SHOVEL", "STONE_SPADE", null);
        putLegacy(map, "TERRACOTTA", "HARD_CLAY", null);
        putLegacy(map, "OAK_SIGN", "SIGN", null);
        putLegacy(map, "MELON_SLICE", "MELON", null);
        putLegacy(map, "GLISTERING_MELON_SLICE", "SPECKLED_MELON", null);
        putLegacy(map, "STONE_BRICKS", "SMOOTH_BRICK", null);
        putLegacy(map, "DANDELION", "YELLOW_FLOWER", null);
        putLegacy(map, "POPPY", "RED_ROSE", null);
        return map;
    }

    private static void putLegacy(Map<String, ResolvedMaterial> map, String modern, String legacy, Short data) {
        Material mat = Material.getMaterial(legacy);
        if (mat != null) map.put(modern, new ResolvedMaterial(mat, data));
    }

    public static final class ResolvedMaterial {
        public static final ResolvedMaterial EMPTY = new ResolvedMaterial(null, null);

        private final Material material;
        private final Short legacyData;

        public ResolvedMaterial(Material material, Short legacyData) {
            this.material = material;
            this.legacyData = legacyData;
        }

        public Material getMaterial() { return material; }
        public Short getLegacyData() { return legacyData; }
        public boolean isValid() { return material != null && material != Material.AIR; }
    }
}
