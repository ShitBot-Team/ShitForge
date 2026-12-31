package com.shitbot.shitforge.economy;

import com.shitbot.shitforge.compat.ReflectUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Cached-reflection adapter for CoinsEngine / ExcellentEconomy
 * (its public Maven artifact is unavailable on NightExpress repo).
 */
public final class CoinsEngineProvider implements EconomyProvider {
    private volatile boolean initialized;
    private volatile Method getCurrency;
    private volatile Method getBalance;
    private volatile Method addBalance;
    private volatile Method removeBalance;
    private volatile Method formatCurrency;

    @Override
    public String key() { return "coinsengine"; }

    @Override
    public String displayName() { return "CoinsEngine"; }

    @Override
    public boolean isAvailable() {
        if (!Bukkit.getPluginManager().isPluginEnabled("CoinsEngine")) return false;
        ensureInitialized();
        return getCurrency != null && getBalance != null && addBalance != null && removeBalance != null;
    }

    @Override
    public synchronized void refresh() {
        initialized = false;
        ensureInitialized();
    }

    @Override
    public double balance(Player player, String currencyId) {
        if (!isAvailable() || player == null) return 0D;
        Object currency = resolveCurrency(currencyId);
        if (currency == null) return 0D;
        Object value = ReflectUtil.invoke(getBalance, null, player, currency);
        return value instanceof Number ? ((Number) value).doubleValue() : 0D;
    }

    @Override
    public boolean withdraw(Player player, String currencyId, double amount) {
        if (amount <= 0D) return true;
        if (!isAvailable() || player == null) return false;
        Object currency = resolveCurrency(currencyId);
        if (currency == null) return false;
        if (balance(player, currencyId) + 1.0E-9D < amount) return false;
        try {
            ReflectUtil.invokeOrThrow(removeBalance, null, player, currency, amount);
            return true;
        } catch (Throwable t) {
            // Never report success when CoinsEngine rejected or failed the withdrawal.
            return false;
        }
    }

    @Override
    public boolean deposit(Player player, String currencyId, double amount) {
        if (amount <= 0D) return true;
        if (!isAvailable() || player == null) return false;
        Object currency = resolveCurrency(currencyId);
        if (currency == null) return false;
        try {
            ReflectUtil.invokeOrThrow(addBalance, null, player, currency, amount);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public String format(String currencyId, double amount) {
        if (isAvailable() && formatCurrency != null) {
            Object currency = resolveCurrency(currencyId);
            if (currency != null) {
                Object formatted = ReflectUtil.invoke(formatCurrency, currency, amount);
                if (formatted instanceof String) return (String) formatted;
            }
        }
        return String.format(Locale.ROOT, "%.2f", amount);
    }

    private Object resolveCurrency(String currencyId) {
        if (currencyId == null || currencyId.isEmpty() || getCurrency == null) return null;
        return ReflectUtil.invoke(getCurrency, null, currencyId);
    }

    private synchronized void ensureInitialized() {
        if (initialized) return;
        Class<?> apiClass = ReflectUtil.findClass("su.nightexpress.coinsengine.api.CoinsEngineAPI");
        Class<?> currencyClass = ReflectUtil.findClass("su.nightexpress.coinsengine.api.currency.Currency");
        if (apiClass == null || currencyClass == null) {
            getCurrency = null;
            getBalance = null;
            addBalance = null;
            removeBalance = null;
            formatCurrency = null;
            initialized = true;
            return;
        }
        getCurrency = ReflectUtil.findMethod(apiClass, "getCurrency", String.class);
        getBalance = ReflectUtil.findMethod(apiClass, "getBalance", Player.class, currencyClass);
        addBalance = ReflectUtil.findMethod(apiClass, "addBalance", Player.class, currencyClass, double.class);
        removeBalance = ReflectUtil.findMethod(apiClass, "removeBalance", Player.class, currencyClass, double.class);
        formatCurrency = ReflectUtil.findMethod(currencyClass, "format", double.class);
        initialized = true;
    }
}
