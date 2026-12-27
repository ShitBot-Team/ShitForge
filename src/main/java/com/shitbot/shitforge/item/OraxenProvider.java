package com.shitbot.shitforge.item;

import com.shitbot.shitforge.compat.ReflectUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;

/**
 * Cached-reflection adapter for Oraxen (API artifact requires Java 21).
 */
public final class OraxenProvider implements ItemProvider {
    private volatile boolean initialized;
    private volatile Method getItemById;
    private volatile Method getIdByItem;
    private volatile Method builderBuild;

    @Override
    public String key() { return "oraxen"; }

    @Override
    public String displayName() { return "Oraxen"; }

    @Override
    public boolean isAvailable() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Oraxen")) return false;
        ensureInitialized();
        return getItemById != null && getIdByItem != null;
    }

    @Override
    public ItemStack generate(Player player, String id, int amount) {
        if (!isAvailable() || id == null || id.isEmpty()) return null;
        Object builder = ReflectUtil.invoke(getItemById, null, id);
        if (builder == null) return null;
        if (builderBuild == null) {
            builderBuild = ReflectUtil.findMethod(builder.getClass(), "build");
        }
        Object built = ReflectUtil.invoke(builderBuild, builder);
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
            Object actualId = ReflectUtil.invoke(getIdByItem, null, stack);
            return actualId instanceof String && id.equals(actualId);
        };
    }

    @Override
    public void refresh() {
        initialized = false;
        getItemById = null;
        getIdByItem = null;
        builderBuild = null;
    }

    private synchronized void ensureInitialized() {
        if (initialized) return;
        Class<?> api = ReflectUtil.findClass("io.th0rgal.oraxen.api.OraxenItems");
        if (api != null) {
            getItemById = ReflectUtil.findMethod(api, "getItemById", String.class);
            getIdByItem = ReflectUtil.findMethod(api, "getIdByItem", ItemStack.class);
        }
        initialized = true;
    }
}
