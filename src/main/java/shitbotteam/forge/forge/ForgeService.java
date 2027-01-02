package shitbotteam.forge.forge;

import shitbotteam.forge.ShitForgePlugin;
import shitbotteam.forge.compat.InventoryCompat;
import shitbotteam.forge.config.ConfigSnapshot;
import shitbotteam.forge.economy.EconomyService;
import shitbotteam.forge.item.ItemMatcher;
import shitbotteam.forge.item.ItemService;
import shitbotteam.forge.model.CurrencyCost;
import shitbotteam.forge.model.ItemRef;
import shitbotteam.forge.model.Recipe;
import shitbotteam.forge.model.RecipeMaterial;
import shitbotteam.forge.util.ColorUtil;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Atomic per-player forge transaction executor.
 * Must execute on the player's owning entity/main thread; audit logs are dispatched asynchronously.
 */
public final class ForgeService {
    private final ShitForgePlugin plugin;
    private final ItemService items;
    private final EconomyService economy;
    private final AuditLogger auditLogger;
    private final Set<UUID> activeTransactions = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());

    public ForgeService(ShitForgePlugin plugin, ItemService items, EconomyService economy, AuditLogger auditLogger) {
        this.plugin = plugin;
        this.items = items;
        this.economy = economy;
        this.auditLogger = auditLogger;
    }

    public ForgeResult forge(Player player, Recipe recipe) {
        if (player == null) return ForgeResult.fail("forge-failed");
        ConfigSnapshot config = plugin.getSnapshot();
        boolean lockEnabled = config.isTransactionLock();
        UUID playerId = player.getUniqueId();
        if (lockEnabled && !activeTransactions.add(playerId)) {
            return ForgeResult.fail("transaction-busy");
        }
        try {
            ForgeResult result = forgeLocked(player, recipe, config);
            playSound(player, result.isSuccess()
                    ? (recipe == null ? "" : recipe.getSuccessSound())
                    : (recipe == null ? "" : recipe.getFailSound()));
            return result;
        } finally {
            if (lockEnabled) activeTransactions.remove(playerId);
        }
    }

    private ForgeResult forgeLocked(Player player, Recipe recipe, ConfigSnapshot config) {
        if (!player.isOnline()) return ForgeResult.fail("forge-failed");
        if (recipe == null || !recipe.isEnabled()) return ForgeResult.fail("recipe-missing");
        if (!recipe.getPermission().isEmpty() && !player.hasPermission(recipe.getPermission())) {
            return ForgeResult.fail("no-permission");
        }

        if (!items.isAvailable(recipe.getOutput())) {
            return ForgeResult.fail("provider-unavailable", singletonMap("provider", items.providerName(recipe.getOutput())));
        }

        ItemStack outputPrototype = items.generate(player, recipe.getOutput(), 1);
        if (InventoryCompat.isAir(outputPrototype)) {
            audit(config, player, recipe, "FAIL", "reason=item-generate-failed");
            return ForgeResult.fail("item-generate-failed");
        }
        List<ItemStack> outputs = splitOutput(outputPrototype, recipe.getOutputAmount());

        PlayerInventory playerInventory = player.getInventory();
        ItemStack[] inventoryContents = InventoryCompat.getStorageContents(playerInventory);
        boolean requireEmpty = config.isRequireEmptySlot();
        if (requireEmpty && !hasOutputCapacity(inventoryContents, outputs, true)) {
            return ForgeResult.fail("inventory-full");
        }

        Map<ItemRef, Integer> required = recipe.getAggregatedMaterials();
        Map<ItemRef, ItemMatcher> matchers = new LinkedHashMap<>(required.size());
        for (ItemRef ref : required.keySet()) {
            if (!items.isAvailable(ref)) {
                return ForgeResult.fail("provider-unavailable", singletonMap("provider", items.providerName(ref)));
            }
            matchers.put(ref, items.prepareMatcher(ref));
        }

        // Simulate consumption against a working copy first (specific RPG matchers before vanilla)
        // so overlapping matchers cannot double-count or steal custom RPG items meant for another slot.
        ItemStack[] working = cloneContents(inventoryContents);
        Map<ItemRef, Integer> availableCounts = new LinkedHashMap<>(required.size());
        ItemRef missing = consumeDisjoint(working, required, matchers, availableCounts);
        if (missing != null) {
            Map<String, String> ph = new LinkedHashMap<>();
            ph.put("material", materialName(player, recipe, missing));
            ph.put("required", String.valueOf(required.get(missing)));
            ph.put("owned", String.valueOf(availableCounts.getOrDefault(missing, 0)));
            return ForgeResult.fail("missing-material", ph);
        }

        if (!requireEmpty && !hasOutputCapacity(working, outputs, false)) {
            return ForgeResult.fail("inventory-full");
        }

        List<CurrencyCost> costs = recipe.getCosts();
        for (CurrencyCost cost : costs) {
            if (!economy.isAvailable(cost.getProvider())) {
                return ForgeResult.fail("no-economy", singletonMap("currency", cost.key()));
            }
            double balance = economy.balance(player, cost);
            if (balance + 1.0E-9D < cost.getAmount()) {
                Map<String, String> ph = new LinkedHashMap<>();
                ph.put("currency", cost.key());
                ph.put("cost", economy.format(cost));
                ph.put("balance", economy.format(cost.getProvider(), cost.getCurrencyId(), balance));
                return ForgeResult.fail("vault".equals(cost.getProvider()) ? "not-enough-money" : "not-enough-currency", ph);
            }
        }

        ItemStack[] snapshot = cloneContents(inventoryContents);
        List<CurrencyCost> withdrawn = new ArrayList<>(costs.size());
        try {
            InventoryCompat.setStorageContents(playerInventory, working);

            for (CurrencyCost cost : costs) {
                if (!economy.withdraw(player, cost)) {
                    rollback(player, playerInventory, snapshot, withdrawn, recipe);
                    audit(config, player, recipe, "ROLLBACK", "reason=withdraw-failed,currency=" + cost.key());
                    return ForgeResult.fail("forge-failed");
                }
                withdrawn.add(cost);
            }

            Map<Integer, ItemStack> leftovers = playerInventory.addItem(outputs.toArray(new ItemStack[0]));
            if (!leftovers.isEmpty()) {
                rollback(player, playerInventory, snapshot, withdrawn, recipe);
                audit(config, player, recipe, "ROLLBACK", "reason=add-item-leftover");
                return ForgeResult.fail("forge-failed");
            }

            String costText = formatAllCosts(costs);
            audit(config, player, recipe, "SUCCESS", "output=" + recipe.getOutput() + "x" + recipe.getOutputAmount()
                    + ",costs=" + costs);

            Map<String, String> ph = new LinkedHashMap<>();
            ph.put("item", ColorUtil.plainItemName(outputPrototype, config.getMessage("values.unknown-item")));
            ph.put("amount", String.valueOf(recipe.getOutputAmount()));
            ph.put("cost", costText);
            return ForgeResult.ok("forge-success", ph);
        } catch (Throwable t) {
            rollback(player, playerInventory, snapshot, withdrawn, recipe);
            audit(config, player, recipe, "ERROR", "exception=" + t.getClass().getSimpleName() + ":" + t.getMessage());
            Map<String, String> errPh = new LinkedHashMap<>(4);
            errPh.put("player", player.getName());
            errPh.put("recipe", recipe.getId());
            errPh.put("error", String.valueOf(t.getMessage()));
            plugin.log(Level.SEVERE, "log.forge-exception", errPh);
            return ForgeResult.fail("forge-failed");
        }
    }

    private void rollback(Player player, PlayerInventory inventory, ItemStack[] snapshot,
                          List<CurrencyCost> withdrawn, Recipe recipe) {
        try {
            InventoryCompat.setStorageContents(inventory, snapshot);
        } catch (Throwable t) {
            Map<String, String> errPh = new LinkedHashMap<>(2);
            errPh.put("player", player.getName());
            errPh.put("recipe", recipe.getId());
            plugin.log(Level.SEVERE, "log.rollback-inventory-failed", errPh);
        }
        for (int i = withdrawn.size() - 1; i >= 0; i--) {
            CurrencyCost cost = withdrawn.get(i);
            if (!economy.deposit(player, cost)) {
                Map<String, String> errPh = new LinkedHashMap<>(4);
                errPh.put("player", player.getName());
                errPh.put("recipe", recipe.getId());
                errPh.put("cost", String.valueOf(cost));
                plugin.log(Level.SEVERE, "log.rollback-currency-failed", errPh);
            }
        }
    }

    /**
     * Consumes required materials in-place from working inventory contents.
     * Non-vanilla RPG matchers run before vanilla matchers so overlapping matchers
     * cannot double-count or consume custom items needed by another requirement.
     *
     * @return the first unsatisfied material reference, or {@code null} when all are satisfied.
     */
    static ItemRef consumeDisjoint(ItemStack[] working,
                                   Map<ItemRef, Integer> required,
                                   Map<ItemRef, ItemMatcher> matchers,
                                   Map<ItemRef, Integer> availableOut) {
        if (required == null || required.isEmpty()) return null;

        List<ItemRef> ordered = new ArrayList<>(required.size());
        for (ItemRef ref : required.keySet()) {
            if (!"vanilla".equals(ref.getProvider())) ordered.add(ref);
        }
        for (ItemRef ref : required.keySet()) {
            if ("vanilla".equals(ref.getProvider())) ordered.add(ref);
        }

        for (ItemRef ref : ordered) {
            int needed = required.get(ref);
            ItemMatcher matcher = matchers.get(ref);
            if (matcher == null) {
                availableOut.put(ref, 0);
                return ref;
            }
            int taken = 0;
            for (int i = 0; i < working.length && taken < needed; i++) {
                ItemStack stack = working[i];
                if (InventoryCompat.isAir(stack) || !matcher.matches(stack)) continue;
                int take = Math.min(needed - taken, stack.getAmount());
                int left = stack.getAmount() - take;
                taken += take;
                if (left <= 0) {
                    working[i] = null;
                } else {
                    ItemStack clone = stack.clone();
                    clone.setAmount(left);
                    working[i] = clone;
                }
            }
            availableOut.put(ref, taken);
            if (taken < needed) return ref;
        }
        return null;
    }

    public static boolean hasOutputCapacity(ItemStack[] contents, List<ItemStack> outputs, boolean requireEmpty) {
        if (requireEmpty) {
            int empty = 0;
            for (ItemStack stack : contents) {
                if (InventoryCompat.isAir(stack)) empty++;
            }
            return empty >= outputs.size();
        }
        ItemStack[] simulated = cloneContents(contents);
        for (ItemStack output : outputs) {
            int remaining = output.getAmount();
            int maxStack = Math.max(1, output.getMaxStackSize());
            for (ItemStack stack : simulated) {
                if (InventoryCompat.isAir(stack) || !stack.isSimilar(output)) continue;
                int space = stack.getMaxStackSize() - stack.getAmount();
                if (space <= 0) continue;
                int add = Math.min(space, remaining);
                stack.setAmount(stack.getAmount() + add);
                remaining -= add;
                if (remaining <= 0) break;
            }
            for (int i = 0; i < simulated.length && remaining > 0; i++) {
                if (!InventoryCompat.isAir(simulated[i])) continue;
                int add = Math.min(maxStack, remaining);
                ItemStack clone = output.clone();
                clone.setAmount(add);
                simulated[i] = clone;
                remaining -= add;
            }
            if (remaining > 0) return false;
        }
        return true;
    }

    private String materialName(Player player, Recipe recipe, ItemRef ref) {
        for (RecipeMaterial material : recipe.getMaterials()) {
            if (material.getItem().equals(ref)
                    && material.getDisplayName() != null && !material.getDisplayName().isEmpty()) {
                return ColorUtil.color(material.getDisplayName());
            }
        }
        ItemStack display = items.generate(player, ref, 1);
        return display == null
                ? ref.toString()
                : ColorUtil.plainItemName(display, plugin.getSnapshot().getMessage("values.unknown-item"));
    }

    private String formatAllCosts(List<CurrencyCost> costs) {
        if (costs.isEmpty()) return "0";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < costs.size(); i++) {
            if (i > 0) sb.append(", ");
            CurrencyCost c = costs.get(i);
            sb.append(economy.format(c));
        }
        return sb.toString();
    }

    private void audit(ConfigSnapshot config, Player player, Recipe recipe, String status, String detail) {
        if (auditLogger != null && config.isAuditLogEnabled()) {
            auditLogger.log(player.getName(), recipe.getId(), status, detail);
        }
    }

    private static void playSound(Player player, String spec) {
        if (spec == null || spec.trim().isEmpty()) return;
        String trimmed = spec.trim();
        if (trimmed.regionMatches(true, 0, "minecraft:", 0, 10)) trimmed = trimmed.substring(10);
        String[] parts = trimmed.split(":");
        String rawName = parts[0].trim();
        if (rawName.isEmpty()) return;
        float volume = parts.length >= 2 ? parseFloat(parts[1], 1.0F) : 1.0F;
        float pitch = parts.length >= 3 ? parseFloat(parts[2], 1.0F) : 1.0F;
        try {
            if (rawName.indexOf('.') >= 0) {
                // Namespaced sound key such as "entity.player.levelup" (also works for resource-pack sounds).
                player.playSound(player.getLocation(), rawName.toLowerCase(Locale.ROOT), volume, pitch);
                return;
            }
            String enumName = rawName.toUpperCase(Locale.ROOT);
            try {
                Sound sound = Sound.valueOf(enumName);
                player.playSound(player.getLocation(), sound, volume, pitch);
            } catch (IllegalArgumentException ignored) {
                // Sound enum names vary across 1.8 / 1.9+ / 1.13+; ignore unknown names gracefully.
            } catch (LinkageError modernSoundApi) {
                // Sound is a registry interface on newer APIs; fall back to the key form.
                player.playSound(player.getLocation(), enumName.toLowerCase(Locale.ROOT).replace('_', '.'), volume, pitch);
            }
        } catch (Throwable ignored) {
            // Feedback sounds must never break a completed forge transaction.
        }
    }

    private static float parseFloat(String raw, float fallback) {
        try {
            return Float.parseFloat(raw.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static List<ItemStack> splitOutput(ItemStack prototype, int total) {
        int max = Math.max(1, prototype.getMaxStackSize());
        List<ItemStack> stacks = new ArrayList<>((total + max - 1) / max);
        int left = total;
        while (left > 0) {
            int amount = Math.min(max, left);
            ItemStack clone = prototype.clone();
            clone.setAmount(amount);
            stacks.add(clone);
            left -= amount;
        }
        return stacks;
    }

    private static ItemStack[] cloneContents(ItemStack[] source) {
        ItemStack[] clone = new ItemStack[source.length];
        for (int i = 0; i < source.length; i++) {
            clone[i] = source[i] == null ? null : source[i].clone();
        }
        return clone;
    }

    private static Map<String, String> singletonMap(String key, String value) {
        Map<String, String> map = new LinkedHashMap<>(2);
        map.put(key, value);
        return map;
    }
}
