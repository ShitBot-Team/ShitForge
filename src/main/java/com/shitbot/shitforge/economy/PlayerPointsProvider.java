package com.shitbot.shitforge.economy;

import org.black_ixx.playerpoints.PlayerPoints;
import org.black_ixx.playerpoints.PlayerPointsAPI;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Direct PlayerPoints API provider.
 */
public final class PlayerPointsProvider implements EconomyProvider {
    private volatile PlayerPointsAPI api;

    public PlayerPointsProvider() {
        refresh();
    }

    @Override
    public String key() { return "playerpoints"; }

    @Override
    public String displayName() { return "PlayerPoints"; }

    @Override
    public void refresh() {
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("PlayerPoints");
            if (plugin != null && plugin.isEnabled() && plugin instanceof PlayerPoints) {
                api = ((PlayerPoints) plugin).getAPI();
                return;
            }
            api = null;
        } catch (Throwable ignored) {
            api = null;
        }
    }

    @Override
    public boolean isAvailable() { return api != null; }

    @Override
    public double balance(Player player, String currencyId) {
        PlayerPointsAPI current = api;
        return (current == null || player == null) ? 0D : current.look(player.getUniqueId());
    }

    @Override
    public boolean withdraw(Player player, String currencyId, double amount) {
        if (amount <= 0D) return true;
        PlayerPointsAPI current = api;
        int whole = (int) Math.ceil(amount - 1.0E-9D);
        return current != null && player != null && whole > 0 && current.take(player.getUniqueId(), whole);
    }

    @Override
    public boolean deposit(Player player, String currencyId, double amount) {
        if (amount <= 0D) return true;
        PlayerPointsAPI current = api;
        int whole = (int) Math.ceil(amount - 1.0E-9D);
        return current != null && player != null && whole > 0 && current.give(player.getUniqueId(), whole);
    }

    @Override
    public String format(String currencyId, double amount) {
        int whole = (int) Math.ceil(amount - 1.0E-9D);
        return String.valueOf(whole);
    }
}
