package com.shitbot.shitforge.model;

import java.util.Locale;

/**
 * Immutable currency requirement attached to a recipe.
 * Examples: provider="vault", currencyId=""; provider="playerpoints", currencyId="";
 * provider="coinsengine", currencyId="gems".
 */
public final class CurrencyCost {
    private final String provider;
    private final String currencyId;
    private final double amount;
    private final String key;

    public CurrencyCost(String provider, String currencyId, double amount) {
        this.provider = provider == null ? "" : provider.toLowerCase(Locale.ROOT);
        this.currencyId = currencyId == null ? "" : currencyId.trim();
        this.amount = Math.max(0D, amount);
        this.key = this.currencyId.isEmpty() ? this.provider : this.provider + ":" + this.currencyId;
    }

    public String getProvider() { return provider; }
    public String getCurrencyId() { return currencyId; }
    public double getAmount() { return amount; }
    public String key() { return key; }

    @Override
    public String toString() { return key + "=" + amount; }
}
