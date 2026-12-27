package com.shitbot.shitforge.item;

import com.shitbot.shitforge.compat.ReflectUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;

/**
 * Cached-reflection adapter for CraftEngine (API artifact requires Java 21).
 * Verified against CraftEngine 26.12.1: CraftEngineItems#byId(String) -> BukkitItemDefinition#buildBukkitItem(Player)
 * and CraftEngineItems#getCustomItemId(ItemStack) -> Key#asString().
 */
public final class CraftEngineProvider implements ItemProvider {
    private volatile boolean initialized;
    private volatile Method byId;
    private volatile Method getCustomItemId;
    private volatile Method buildBukkitItemPlayer;
    private volatile Method buildBukkitItemEmpty;
    private volatile Method keyAsString;

    @Override
    public String key() { return "craftengine"; }

    @Override
    public String displayName() { return "CraftEngine"; }

    @Override
    public boolean isAvailable() {
        if (!Bukkit.getPluginManager().isPluginEnabled("CraftEngine")) return false;
        ensureInitialized();
        return byId != null && getCustomItemId != null;
    }

    @Override
    public ItemStack generate(Player player, String id, int amount) {
        if (!isAvailable() || id == null || id.isEmpty()) return null;
        Object definition = ReflectUtil.invoke(byId, null, id);
        if (definition == null) return null;
        if (buildBukkitItemPlayer == null && buildBukkitItemEmpty == null) {
            buildBukkitItemPlayer = ReflectUtil.findMethod(definition.getClass(), "buildBukkitItem", Player.class);
            buildBukkitItemEmpty = ReflectUtil.findMethod(definition.getClass(), "buildBukkitItem");
        }
        Object built = buildBukkitItemPlayer != null
                ? ReflectUtil.invoke(buildBukkitItemPlayer, definition, player)
                : ReflectUtil.invoke(buildBukkitItemEmpty, definition);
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
            Object key = ReflectUtil.invoke(getCustomItemId, null, stack);
            if (key == null) return false;
            if (keyAsString == null) {
                keyAsString = ReflectUtil.findMethod(key.getClass(), "asString");
            }
            Object actual = keyAsString != null ? ReflectUtil.invoke(keyAsString, key) : key.toString();
            return actual instanceof String && id.equals(actual);
        };
    }

    @Override
    public void refresh() {
        initialized = false;
        byId = null;
        getCustomItemId = null;
        buildBukkitItemPlayer = null;
        buildBukkitItemEmpty = null;
        keyAsString = null;
    }

    private synchronized void ensureInitialized() {
        if (initialized) return;
        Class<?> api = ReflectUtil.findClass("net.momirealms.craftengine.bukkit.api.CraftEngineItems");
        if (api != null) {
            byId = ReflectUtil.findMethod(api, "byId", String.class);
            getCustomItemId = ReflectUtil.findMethod(api, "getCustomItemId", ItemStack.class);
        }
        initialized = true;
    }
}
