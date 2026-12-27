package com.shitbot.shitforge.item;

import com.shitbot.shitforge.compat.ReflectUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Cached-reflection adapter for MMOItems + MythicLib
 * (upstream MMOItems parent POM is absent on nexus.phoenixdevt.fr, breaking clean Maven builds).
 * Item id format: "TYPE:ID" (for example "SWORD:FIRE_BLADE").
 */
public final class MmoItemsProvider implements ItemProvider {
    private volatile boolean initialized;
    private volatile Field pluginField;
    private volatile Method getItem;
    private volatile Method nbtGet;
    private volatile Method nbtHasType;
    private volatile Method nbtGetType;
    private volatile Method nbtGetString;

    @Override
    public String key() { return "mmoitems"; }

    @Override
    public String displayName() { return "MMOItems"; }

    @Override
    public boolean isAvailable() {
        if (!Bukkit.getPluginManager().isPluginEnabled("MMOItems")) return false;
        ensureInitialized();
        return pluginField != null && getItem != null && nbtGet != null
                && nbtHasType != null && nbtGetType != null && nbtGetString != null;
    }

    @Override
    public ItemStack generate(Player player, String id, int amount) {
        if (!isAvailable()) return null;
        ParsedMmoId parsed = parseId(id);
        if (parsed == null) return null;
        Object pluginInstance = ReflectUtil.getFieldValue(pluginField, null);
        if (pluginInstance == null) return null;
        Object built = ReflectUtil.invoke(getItem, pluginInstance, parsed.type, parsed.itemId);
        if (!(built instanceof ItemStack)) return null;
        ItemStack stack = ((ItemStack) built).clone();
        stack.setAmount(Math.max(1, amount));
        return stack;
    }

    @Override
    public boolean matches(ItemStack stack, String id) {
        return prepareMatcher(id).matches(stack);
    }

    @Override
    public ItemMatcher prepareMatcher(String id) {
        if (!isAvailable()) return stack -> false;
        final ParsedMmoId parsed = parseId(id);
        if (parsed == null) return stack -> false;
        return stack -> {
            if (stack == null) return false;
            Object nbt = ReflectUtil.invoke(nbtGet, null, stack);
            if (nbt == null) return false;
            if (!Boolean.TRUE.equals(ReflectUtil.invoke(nbtHasType, nbt))) return false;
            Object actualType = ReflectUtil.invoke(nbtGetType, nbt);
            Object actualId = ReflectUtil.invoke(nbtGetString, nbt, "MMOITEMS_ITEM_ID");
            return actualType instanceof String && actualId instanceof String
                    && parsed.type.equalsIgnoreCase((String) actualType)
                    && parsed.itemId.equalsIgnoreCase((String) actualId);
        };
    }

    @Override
    public void refresh() {
        initialized = false;
        pluginField = null;
        getItem = null;
        nbtGet = null;
        nbtHasType = null;
        nbtGetType = null;
        nbtGetString = null;
    }

    private synchronized void ensureInitialized() {
        if (initialized) return;
        Class<?> mmoClass = ReflectUtil.findClass("net.Indyuce.mmoitems.MMOItems");
        Class<?> nbtClass = ReflectUtil.findClass("io.lumine.mythic.lib.api.item.NBTItem");
        if (mmoClass != null && nbtClass != null) {
            pluginField = ReflectUtil.findDeclaredField(mmoClass, "plugin");
            getItem = ReflectUtil.findMethod(mmoClass, "getItem", String.class, String.class);
            nbtGet = ReflectUtil.findMethod(nbtClass, "get", ItemStack.class);
            nbtHasType = ReflectUtil.findMethod(nbtClass, "hasType");
            nbtGetType = ReflectUtil.findMethod(nbtClass, "getType");
            nbtGetString = ReflectUtil.findMethod(nbtClass, "getString", String.class);
        }
        initialized = true;
    }

    private static ParsedMmoId parseId(String raw) {
        if (raw == null) return null;
        int sep = raw.indexOf(':');
        if (sep <= 0 || sep >= raw.length() - 1) return null;
        String type = raw.substring(0, sep).trim().toUpperCase(Locale.ROOT);
        String itemId = raw.substring(sep + 1).trim();
        return (type.isEmpty() || itemId.isEmpty()) ? null : new ParsedMmoId(type, itemId);
    }

    private static final class ParsedMmoId {
        private final String type;
        private final String itemId;

        private ParsedMmoId(String type, String itemId) {
            this.type = type;
            this.itemId = itemId;
        }
    }
}
