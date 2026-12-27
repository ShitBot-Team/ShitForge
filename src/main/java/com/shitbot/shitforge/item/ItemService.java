package com.shitbot.shitforge.item;

import com.shitbot.shitforge.compat.InventoryCompat;
import com.shitbot.shitforge.compat.MaterialCompat;
import com.shitbot.shitforge.compat.ReflectUtil;
import com.shitbot.shitforge.model.ItemRef;
import com.shitbot.shitforge.util.ColorUtil;
import com.shitbot.shitforge.util.PlaceholderUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Central RPG and vanilla item provider registry.
 * Detects plugin versions dynamically (e.g. MythicMobs 5 vs 4) and only instantiates active bridges.
 */
public final class ItemService {
    // Copy-on-write snapshot map so Folia region threads can read without locking or CME.
    private volatile Map<String, ItemProvider> providers = Collections.emptyMap();

    public ItemService() {
        register(new VanillaItemProvider());
        registerMythicMobs();
        registerIfPresent("NeigeItems", "pers.neige.neigeitems.manager.ItemManager", NeigeItemsProvider::new);
        registerIfPresent("ItemsAdder", "dev.lone.itemsadder.api.CustomStack", ItemsAdderProvider::new);
        register(new OraxenProvider());
        register(new NexoProvider());
        register(new CraftEngineProvider());
        register(new SxItemProvider());
        register(new MmoItemsProvider());
    }

    public synchronized void register(ItemProvider provider) {
        if (provider == null) return;
        Map<String, ItemProvider> copy = new LinkedHashMap<>(providers);
        copy.put(provider.key().toLowerCase(Locale.ROOT), provider);
        providers = Collections.unmodifiableMap(copy);
    }

    public synchronized void refreshHooks() {
        if (!providers.containsKey("mythicmobs")) registerMythicMobs();
        if (!providers.containsKey("neigeitems")) {
            registerIfPresent("NeigeItems", "pers.neige.neigeitems.manager.ItemManager", NeigeItemsProvider::new);
        }
        if (!providers.containsKey("itemsadder")) {
            registerIfPresent("ItemsAdder", "dev.lone.itemsadder.api.CustomStack", ItemsAdderProvider::new);
        }
        for (ItemProvider provider : providers.values()) {
            provider.refresh();
        }
    }

    public Map<String, ItemProvider> providers() {
        return providers;
    }

    public ItemProvider provider(ItemRef ref) {
        return ref == null ? null : providers.get(ref.getProvider());
    }

    public boolean isAvailable(ItemRef ref) {
        ItemProvider provider = provider(ref);
        return provider != null && provider.isAvailable();
    }

    public String providerName(ItemRef ref) {
        ItemProvider provider = provider(ref);
        return provider == null ? (ref == null ? "unknown" : ref.getProvider()) : provider.displayName();
    }

    public ItemStack generate(Player player, ItemRef ref, int amount) {
        ItemProvider provider = provider(ref);
        return provider == null ? null : provider.generate(player, ref.getId(), amount);
    }

    public ItemMatcher prepareMatcher(ItemRef ref) {
        ItemProvider provider = provider(ref);
        return provider == null ? stack -> false : provider.prepareMatcher(ref.getId());
    }

    public boolean matches(ItemStack stack, ItemRef ref) {
        return !InventoryCompat.isAir(stack) && prepareMatcher(ref).matches(stack);
    }

    public int count(ItemStack[] contents, ItemRef ref) {
        if (contents == null || ref == null) return 0;
        ItemMatcher matcher = prepareMatcher(ref);
        int total = 0;
        for (ItemStack stack : contents) {
            if (!InventoryCompat.isAir(stack) && matcher.matches(stack)) {
                total += stack.getAmount();
            }
        }
        return total;
    }

    /**
     * Counts all requested references in a single inventory pass while preparing each matcher once.
     */
    public Map<ItemRef, Integer> countAll(ItemStack[] contents, Collection<ItemRef> refs) {
        Map<ItemRef, Integer> result = new LinkedHashMap<>();
        if (contents == null || refs == null || refs.isEmpty()) return result;

        Set<ItemRef> unique = new LinkedHashSet<>(refs);
        List<ItemRef> refList = new ArrayList<>(unique.size());
        List<ItemMatcher> matchers = new ArrayList<>(unique.size());
        int[] counts = new int[unique.size()];
        for (ItemRef ref : unique) {
            refList.add(ref);
            matchers.add(prepareMatcher(ref));
        }

        for (ItemStack stack : contents) {
            if (InventoryCompat.isAir(stack)) continue;
            int amount = stack.getAmount();
            for (int i = 0; i < matchers.size(); i++) {
                if (matchers.get(i).matches(stack)) counts[i] += amount;
            }
        }

        for (int i = 0; i < refList.size(); i++) {
            result.put(refList.get(i), counts[i]);
        }
        return result;
    }

    public ItemStack style(ItemStack base, String name, List<String> replaceLore, List<String> appendLore,
                           Integer modelData, Integer legacyData, Map<String, String> placeholders) {
        if (base == null) return null;
        ItemStack stack = base.clone();

        if (legacyData != null) {
            MaterialCompat.applyDataOrDamage(stack, legacyData);
        }

        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return stack;

        if (name != null && !name.isEmpty()) {
            meta.setDisplayName(ColorUtil.color(PlaceholderUtil.apply(name, placeholders)));
        }

        if (replaceLore != null || appendLore != null) {
            List<String> lore = new ArrayList<>();
            if (replaceLore == null) {
                if (meta.hasLore() && meta.getLore() != null) lore.addAll(meta.getLore());
            } else {
                for (String line : replaceLore) lore.add(ColorUtil.color(PlaceholderUtil.apply(line, placeholders)));
            }
            if (appendLore != null) {
                for (String line : appendLore) lore.add(ColorUtil.color(PlaceholderUtil.apply(line, placeholders)));
            }
            meta.setLore(lore);
        }

        if (modelData != null) {
            MaterialCompat.setCustomModelData(meta, modelData);
        }
        stack.setItemMeta(meta);
        return stack;
    }

    public ItemStack unavailableItem(String text) {
        ItemStack stack = new ItemStack(MaterialCompat.unavailableMaterial());
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ColorUtil.color("&c" + text));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private void registerMythicMobs() {
        if (!Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) return;
        if (ReflectUtil.findClass("io.lumine.mythic.bukkit.MythicBukkit") != null) {
            register(new MythicMobs5Provider());
        } else if (ReflectUtil.findClass("io.lumine.xikage.mythicmobs.MythicMobs") != null) {
            register(new MythicMobs4Provider());
        }
    }

    private void registerIfPresent(String pluginName, String className, ProviderFactory factory) {
        if (Bukkit.getPluginManager().isPluginEnabled(pluginName) && ReflectUtil.findClass(className) != null) {
            register(factory.create());
        }
    }

    @FunctionalInterface
    private interface ProviderFactory {
        ItemProvider create();
    }
}
