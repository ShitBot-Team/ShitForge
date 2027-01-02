package shitbotteam.forge.economy;

import shitbotteam.forge.compat.ReflectUtil;
import shitbotteam.forge.model.CurrencyCost;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.event.server.ServiceRegisterEvent;
import org.bukkit.event.server.ServiceUnregisterEvent;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Unified multi-currency economy registry.
 * Registers Vault directly when available, plus optional PlayerPoints and CoinsEngine hooks.
 */
public final class EconomyService implements Listener {
    private static final String VAULT_ECONOMY_CLASS = "net.milkbowl.vault.economy.Economy";
    // Copy-on-write snapshot map so Folia region threads can read without locking or CME.
    private volatile Map<String, EconomyProvider> providers = Collections.emptyMap();

    public EconomyService() {
        registerIfPresent("Vault", "net.milkbowl.vault.economy.Economy", VaultEconomyProvider::new);
        registerIfPresent("PlayerPoints", "org.black_ixx.playerpoints.PlayerPoints", PlayerPointsProvider::new);
        register(new CoinsEngineProvider());
    }

    public synchronized void register(EconomyProvider provider) {
        if (provider == null) return;
        Map<String, EconomyProvider> copy = new LinkedHashMap<>(providers);
        copy.put(provider.key().toLowerCase(Locale.ROOT), provider);
        providers = Collections.unmodifiableMap(copy);
    }

    public synchronized void refresh() {
        if (!providers.containsKey("vault")) {
            registerIfPresent("Vault", VAULT_ECONOMY_CLASS, VaultEconomyProvider::new);
        }
        if (!providers.containsKey("playerpoints")) {
            registerIfPresent("PlayerPoints", "org.black_ixx.playerpoints.PlayerPoints", PlayerPointsProvider::new);
        }
        for (EconomyProvider provider : providers.values()) provider.refresh();
    }

    @EventHandler
    public void onServiceRegister(ServiceRegisterEvent event) {
        if (event.getProvider() != null && VAULT_ECONOMY_CLASS.equals(event.getProvider().getService().getName())) {
            refresh();
        }
    }

    @EventHandler
    public void onServiceUnregister(ServiceUnregisterEvent event) {
        if (event.getProvider() != null && VAULT_ECONOMY_CLASS.equals(event.getProvider().getService().getName())) {
            refresh();
        }
    }

    @EventHandler
    public void onPluginEnable(PluginEnableEvent event) {
        String name = event.getPlugin().getName();
        if ("Vault".equals(name) || "PlayerPoints".equals(name) || "CoinsEngine".equals(name)) {
            refresh();
        }
    }

    @EventHandler
    public void onPluginDisable(PluginDisableEvent event) {
        String name = event.getPlugin().getName();
        if ("Vault".equals(name) || "PlayerPoints".equals(name) || "CoinsEngine".equals(name)) {
            refresh();
        }
    }

    public Map<String, EconomyProvider> providers() {
        return providers;
    }

    public EconomyProvider provider(String key) {
        return key == null ? null : providers.get(key.toLowerCase(Locale.ROOT));
    }

    public boolean isAvailable() {
        return isAvailable("vault");
    }

    public boolean isAvailable(String providerKey) {
        EconomyProvider provider = provider(providerKey);
        return provider != null && provider.isAvailable();
    }

    public String providerName() {
        EconomyProvider vault = provider("vault");
        return (vault == null || !vault.isAvailable()) ? "" : vault.displayName();
    }

    public double balance(Player player) {
        return balance(player, "vault", "");
    }

    public double balance(Player player, CurrencyCost cost) {
        return cost == null ? 0D : balance(player, cost.getProvider(), cost.getCurrencyId());
    }

    public double balance(Player player, String providerKey, String currencyId) {
        EconomyProvider provider = provider(providerKey);
        return (provider == null || !provider.isAvailable()) ? 0D : provider.balance(player, currencyId);
    }

    public boolean withdraw(Player player, CurrencyCost cost) {
        if (cost == null || cost.getAmount() <= 0D) return true;
        EconomyProvider provider = provider(cost.getProvider());
        return provider != null && provider.isAvailable()
                && provider.withdraw(player, cost.getCurrencyId(), cost.getAmount());
    }

    public boolean deposit(Player player, CurrencyCost cost) {
        if (cost == null || cost.getAmount() <= 0D) return true;
        EconomyProvider provider = provider(cost.getProvider());
        return provider != null && provider.isAvailable()
                && provider.deposit(player, cost.getCurrencyId(), cost.getAmount());
    }

    public String format(double value) {
        return format("vault", "", value);
    }

    public String format(CurrencyCost cost) {
        return cost == null ? "0" : format(cost.getProvider(), cost.getCurrencyId(), cost.getAmount());
    }

    public String format(String providerKey, String currencyId, double value) {
        EconomyProvider provider = provider(providerKey);
        if (provider == null) return String.format(Locale.ROOT, "%.2f", value);
        return provider.format(currencyId, value);
    }

    private void registerIfPresent(String pluginName, String className, ProviderFactory factory) {
        if (Bukkit.getPluginManager().isPluginEnabled(pluginName) && ReflectUtil.findClass(className) != null) {
            register(factory.create());
        }
    }

    @FunctionalInterface
    private interface ProviderFactory {
        EconomyProvider create();
    }
}
