package com.shitbot.shitforge.item;

import com.shitbot.shitforge.compat.ReflectUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;

/**
 * Cached-reflection adapter for SX-Item (no public Maven artifact).
 * Verified against Saukiya/SX-Item: SXItem#getItemManager() -> getItem(String, Player, Object...) / getItemKey(ItemStack).
 */
public final class SxItemProvider implements ItemProvider {
    private static final Object[] EMPTY_ARGS = new Object[0];

    private volatile boolean initialized;
    private volatile Method getItemManager;
    private volatile Method getItem;
    private volatile Method getItemKey;

    @Override
    public String key() { return "sxitem"; }

    @Override
    public String displayName() { return "SX-Item"; }

    @Override
    public boolean isAvailable() {
        if (!Bukkit.getPluginManager().isPluginEnabled("SX-Item")) return false;
        ensureInitialized();
        return getItemManager != null && getItem != null && getItemKey != null;
    }

    @Override
    public ItemStack generate(Player player, String id, int amount) {
        if (!isAvailable() || id == null || id.isEmpty()) return null;
        Object manager = ReflectUtil.invoke(getItemManager, null);
        if (manager == null) return null;
        Object built = ReflectUtil.invoke(getItem, manager, id, player, EMPTY_ARGS);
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
            Object manager = ReflectUtil.invoke(getItemManager, null);
            if (manager == null) return false;
            Object actual = ReflectUtil.invoke(getItemKey, manager, stack);
            return actual instanceof String && id.equals(actual);
        };
    }

    @Override
    public void refresh() {
        initialized = false;
        getItemManager = null;
        getItem = null;
        getItemKey = null;
    }

    private synchronized void ensureInitialized() {
        if (initialized) return;
        Class<?> main = ReflectUtil.findClass("github.saukiya.sxitem.SXItem");
        if (main != null) {
            getItemManager = ReflectUtil.findMethod(main, "getItemManager");
            Object manager = ReflectUtil.invoke(getItemManager, null);
            if (manager != null) {
                getItem = ReflectUtil.findMethod(manager.getClass(), "getItem", String.class, Player.class, Object[].class);
                getItemKey = ReflectUtil.findMethod(manager.getClass(), "getItemKey", ItemStack.class);
            }
        }
        initialized = true;
    }
}
