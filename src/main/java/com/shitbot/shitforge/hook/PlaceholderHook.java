package com.shitbot.shitforge.hook;

import com.shitbot.shitforge.ShitForgePlugin;
import com.shitbot.shitforge.compat.ReflectUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Optional PlaceholderAPI integration.
 * Isolates PAPI classes behind a presence check so ShitForge runs cleanly without PlaceholderAPI.
 */
public final class PlaceholderHook {
    private final boolean available;
    private Object expansion;

    public PlaceholderHook() {
        this.available = Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")
                && ReflectUtil.findClass("me.clip.placeholderapi.PlaceholderAPI") != null;
    }

    public boolean isAvailable() { return available; }

    public String apply(Player player, String text) {
        if (!available || player == null || text == null || text.indexOf('%') < 0) {
            return text == null ? "" : text;
        }
        return PlaceholderBridge.apply(player, text);
    }

    public void registerExpansion(ShitForgePlugin plugin) {
        if (!available || expansion != null) return;
        expansion = PlaceholderBridge.register(plugin);
    }

    public void unregisterExpansion() {
        if (!available || expansion == null) return;
        PlaceholderBridge.unregister(expansion);
        expansion = null;
    }

    private static final class PlaceholderBridge {
        private static String apply(Player player, String text) {
            return me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, text);
        }

        private static Object register(ShitForgePlugin plugin) {
            ShitForgeExpansion exp = new ShitForgeExpansion(plugin);
            return exp.register() ? exp : null;
        }

        private static void unregister(Object expansion) {
            if (expansion instanceof ShitForgeExpansion) {
                ((ShitForgeExpansion) expansion).unregister();
            }
        }
    }
}
