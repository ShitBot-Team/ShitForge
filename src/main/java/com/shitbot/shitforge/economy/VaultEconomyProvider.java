package com.shitbot.shitforge.economy;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.Locale;

/**
 * Direct Vault API provider (supports XConomy, EssentialsX, CMI, etc.).
 */
public final class VaultEconomyProvider implements EconomyProvider {
    private volatile Economy economy;

    public VaultEconomyProvider() {
        refresh();
    }

    @Override
    public String key() { return "vault"; }

    @Override
    public String displayName() {
        Economy current = economy;
        return current == null ? "Vault(无)" : current.getName();
    }

    @Override
    public void refresh() {
        try {
            if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) {
                economy = null;
                return;
            }
            RegisteredServiceProvider<Economy> reg =
                    Bukkit.getServicesManager().getRegistration(Economy.class);
            economy = reg == null ? null : reg.getProvider();
        } catch (Throwable ignored) {
            economy = null;
        }
    }

    @Override
    public boolean isAvailable() { return economy != null; }

    @Override
    public double balance(Player player, String currencyId) {
        Economy current = economy;
        return (current == null || player == null) ? 0D : current.getBalance(player);
    }

    @Override
    public boolean withdraw(Player player, String currencyId, double amount) {
        if (amount <= 0D) return true;
        Economy current = economy;
        if (current == null || player == null) return false;
        EconomyResponse res = current.withdrawPlayer(player, amount);
        return res != null && res.transactionSuccess();
    }

    @Override
    public boolean deposit(Player player, String currencyId, double amount) {
        if (amount <= 0D) return true;
        Economy current = economy;
        if (current == null || player == null) return false;
        EconomyResponse res = current.depositPlayer(player, amount);
        return res != null && res.transactionSuccess();
    }

    @Override
    public String format(String currencyId, double amount) {
        Economy current = economy;
        return current == null ? String.format(Locale.ROOT, "%.2f", amount) : current.format(amount);
    }
}
