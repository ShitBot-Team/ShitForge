package com.shitbot.shitforge.economy;

import org.bukkit.entity.Player;

/**
 * SPI for multi-currency economy providers (Vault, PlayerPoints, CoinsEngine, ...).
 */
public interface EconomyProvider {
    String key();

    String displayName();

    boolean isAvailable();

    double balance(Player player, String currencyId);

    boolean withdraw(Player player, String currencyId, double amount);

    boolean deposit(Player player, String currencyId, double amount);

    String format(String currencyId, double amount);

    default void refresh() {}
}
