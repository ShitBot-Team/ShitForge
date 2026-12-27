package com.shitbot.shitforge.item;

import com.shitbot.shitforge.compat.ReflectUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;

/**
 * Cached-reflection adapter for MythicMobs 5.x (Mythic-Dist requires Java 17+).
 * Uses MythicBukkit#inst() -> ItemManager#getItemStack / isMythicItem / getMythicTypeFromItem.
 */
public final class MythicMobs5Provider implements ItemProvider {
    private volatile boolean initialized;
    private volatile Method inst;
    private volatile Method getItemManager;
    private volatile Method getItemStack;
    private volatile Method isMythicItem;
    private volatile Method getMythicTypeFromItem;

    @Override
    public String key() { return "mythicmobs"; }

    @Override
    public String displayName() { return "MythicMobs(v5)"; }

    @Override
    public boolean isAvailable() {
        if (!Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) return false;
        ensureInitialized();
        return inst != null && getItemManager != null && getItemStack != null
                && isMythicItem != null && getMythicTypeFromItem != null;
    }

    @Override
    public ItemStack generate(Player player, String id, int amount) {
        if (!isAvailable() || id == null || id.isEmpty()) return null;
        Object manager = itemManager();
        if (manager == null) return null;
        Object built = ReflectUtil.invoke(getItemStack, manager, id);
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
        if (!isAvailable() || id == null || id.isEmpty()) return stack -> false;
        return stack -> {
            if (stack == null) return false;
            Object manager = itemManager();
            if (manager == null) return false;
            Object isMythic = ReflectUtil.invoke(isMythicItem, manager, stack);
            if (!Boolean.TRUE.equals(isMythic)) return false;
            Object actualType = ReflectUtil.invoke(getMythicTypeFromItem, manager, stack);
            return actualType instanceof String && id.equals(actualType);
        };
    }

    @Override
    public void refresh() {
        initialized = false;
        inst = null;
        getItemManager = null;
        getItemStack = null;
        isMythicItem = null;
        getMythicTypeFromItem = null;
    }

    private Object itemManager() {
        Object mythic = ReflectUtil.invoke(inst, null);
        return mythic == null ? null : ReflectUtil.invoke(getItemManager, mythic);
    }

    private synchronized void ensureInitialized() {
        if (initialized) return;
        Class<?> main = ReflectUtil.findClass("io.lumine.mythic.bukkit.MythicBukkit");
        if (main == null) {
            initialized = true;
            return;
        }
        inst = ReflectUtil.findMethod(main, "inst");
        getItemManager = ReflectUtil.findMethod(main, "getItemManager");
        Object manager = itemManager();
        if (manager == null) {
            initialized = true;
            return;
        }
        Class<?> mgrClass = manager.getClass();
        getItemStack = ReflectUtil.findMethod(mgrClass, "getItemStack", String.class);
        isMythicItem = ReflectUtil.findMethod(mgrClass, "isMythicItem", ItemStack.class);
        getMythicTypeFromItem = ReflectUtil.findMethod(mgrClass, "getMythicTypeFromItem", ItemStack.class);
        initialized = true;
    }
}
