package com.shitbot.shitforge.item;

import com.shitbot.shitforge.compat.ReflectUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;

/**
 * Cached-reflection adapter for Nexo (API artifact requires Java 21).
 */
public final class NexoProvider implements ItemProvider {
    private volatile boolean initialized;
    private volatile Method itemFromId;
    private volatile Method idFromItem;
    private volatile Method builderBuild;

    @Override
    public String key() { return "nexo"; }

    @Override
    public String displayName() { return "Nexo"; }

    @Override
    public boolean isAvailable() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Nexo")) return false;
        ensureInitialized();
        return itemFromId != null && idFromItem != null;
    }

    @Override
    public ItemStack generate(Player player, String id, int amount) {
        if (!isAvailable() || id == null || id.isEmpty()) return null;
        Object builder = ReflectUtil.invoke(itemFromId, null, id);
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
            Object actualId = ReflectUtil.invoke(idFromItem, null, stack);
            return actualId instanceof String && id.equals(actualId);
        };
    }

    @Override
    public void refresh() {
        initialized = false;
        itemFromId = null;
        idFromItem = null;
        builderBuild = null;
    }

    private synchronized void ensureInitialized() {
        if (initialized) return;
        Class<?> api = ReflectUtil.findClass("com.nexomc.nexo.api.NexoItems");
        if (api != null) {
            itemFromId = ReflectUtil.findMethod(api, "itemFromId", String.class);
            idFromItem = ReflectUtil.findMethod(api, "idFromItem", ItemStack.class);
        }
        initialized = true;
    }
}
