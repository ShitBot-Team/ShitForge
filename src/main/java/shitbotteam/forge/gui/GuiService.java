package shitbotteam.forge.gui;

import shitbotteam.forge.ShitForgePlugin;
import shitbotteam.forge.compat.InventoryCompat;
import shitbotteam.forge.compat.MaterialCompat;
import shitbotteam.forge.config.ConfigSnapshot;
import shitbotteam.forge.config.MergedConfig;
import shitbotteam.forge.economy.EconomyService;
import shitbotteam.forge.hook.PlaceholderHook;
import shitbotteam.forge.item.ItemService;
import shitbotteam.forge.model.CurrencyCost;
import shitbotteam.forge.model.ItemRef;
import shitbotteam.forge.model.Recipe;
import shitbotteam.forge.model.RecipeMaterial;
import shitbotteam.forge.util.ColorUtil;
import shitbotteam.forge.util.PlaceholderUtil;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/**
 * Stateless two-layer GUI renderer backed by ConfigSnapshot caches.
 * Reads inventory contents and economy balances at most once per GUI open.
 */
public final class GuiService {
    private final ShitForgePlugin plugin;
    private final ItemService items;
    private final EconomyService economy;
    private final PlaceholderHook placeholders;

    public GuiService(ShitForgePlugin plugin, ItemService items, EconomyService economy, PlaceholderHook placeholders) {
        this.plugin = plugin;
        this.items = items;
        this.economy = economy;
        this.placeholders = placeholders;
    }

    public int getConfiguredMainPageCount() {
        return plugin.getSnapshot().getMaxPage();
    }

    public void openMain(Player player, int requestedPage) {
        openMain(player, requestedPage, false);
    }

    public void openMainFixed(Player player, int requestedPage) {
        openMain(player, requestedPage, true);
    }

    private void openMain(Player player, int requestedPage, boolean fixedPage) {
        ConfigSnapshot snapshot = plugin.getSnapshot();
        YamlConfiguration gui = snapshot.getMainGui();
        int size = clampRows(gui.getInt("rows", 6)) * 9;
        List<Integer> parsedSlots = snapshot.parseSlots(gui.getString("recipe-slots", "0-44"), size);
        List<Integer> recipeSlots = parsedSlots.isEmpty() ? Collections.singletonList(0) : parsedSlots;

        int pages = Math.max(1, snapshot.getMaxPage());
        int page = Math.max(1, Math.min(requestedPage, pages));
        Map<String, String> pagePh = pagePlaceholders(page, pages);
        RenderContext context = new RenderContext(player, snapshot);

        MainGuiHolder holder = new MainGuiHolder(page, fixedPage);
        String defaultMainTitle = snapshot.getMessage("gui.main-title-default");
        String title = formatText(player, snapshot, gui.getString("title", defaultMainTitle), pagePh);
        Inventory inventory = Bukkit.createInventory(holder, size, InventoryCompat.clipTitle(title));
        holder.setInventory(inventory);

        renderMainCustomItems(player, inventory, holder, gui, snapshot, pagePh);
        if (!fixedPage) {
            renderMainNavigation(player, inventory, holder, gui, snapshot, pagePh, "previous-page");
            renderMainNavigation(player, inventory, holder, gui, snapshot, pagePh, "next-page");
        }

        List<Recipe> pageRecipes = snapshot.getRecipesForPage(page);
        int visibleCount = Math.min(pageRecipes.size(), recipeSlots.size());
        for (int i = 0; i < visibleCount; i++) {
            Recipe recipe = pageRecipes.get(i);
            if (!recipe.getPermission().isEmpty() && !player.hasPermission(recipe.getPermission())) continue;
            int slot = recipeSlots.get(i);
            inventory.setItem(slot, buildRecipeIcon(player, recipe, gui, snapshot, context));
            holder.getRecipeSlots().put(slot, recipe.getId());
        }

        if (pageRecipes.size() > recipeSlots.size() && snapshot.shouldWarn("main-page-overflow:" + page)) {
            Map<String, String> warnPh = new LinkedHashMap<>(4);
            warnPh.put("page", String.valueOf(page));
            warnPh.put("count", String.valueOf(pageRecipes.size()));
            warnPh.put("capacity", String.valueOf(recipeSlots.size()));
            plugin.log(Level.WARNING, "log.main-page-overflow", warnPh);
        }

        player.openInventory(inventory);
    }

    public void openRecipe(Player player, String recipeId, int returnPage) {
        openRecipe(player, recipeId, returnPage, false);
    }

    public void openRecipe(Player player, String recipeId, int returnPage, boolean returnFixedPage) {
        ConfigSnapshot snapshot = plugin.getSnapshot();
        Recipe recipe = snapshot.getRecipe(recipeId);
        if (recipe == null || !recipe.isEnabled()) {
            plugin.sendMessage(player, "recipe-missing", Collections.emptyMap());
            return;
        }
        if (!recipe.getPermission().isEmpty() && !player.hasPermission(recipe.getPermission())) {
            plugin.sendMessage(player, "no-permission", Collections.emptyMap());
            return;
        }

        MergedConfig gui = new MergedConfig(snapshot.getForgeDefault(), snapshot.getRecipeGui(recipe));
        int size = clampRows(gui.getInt("rows", 5)) * 9;
        RenderContext context = new RenderContext(player, snapshot);

        // Preview only: clamp so oversized output amounts never create stacks the client rejects
        // (1.20.5+ kicks on item counts above 99).
        ItemStack output = items.generate(player, recipe.getOutput(), Math.min(64, recipe.getOutputAmount()));
        Map<String, String> ph = recipePlaceholders(player, recipe, snapshot, context, output);

        RecipeGuiHolder holder = new RecipeGuiHolder(recipeId, returnPage, returnFixedPage);
        String defaultRecipeTitle = snapshot.getMessage("gui.recipe-title-default");
        String title = formatText(player, snapshot, gui.getString("title", defaultRecipeTitle), ph);
        Inventory inventory = Bukkit.createInventory(holder, size, InventoryCompat.clipTitle(title));
        holder.setInventory(inventory);

        renderMergedCustomItems(player, inventory, holder, gui, snapshot, ph);

        if (output == null) {
            output = items.unavailableItem(snapshot.formatMessage("gui.unavailable-output",
                    Collections.singletonMap("item", String.valueOf(recipe.getOutput()))));
        }
        int outputSlot = validSlot(gui.getInt("output.slot", 13), size);
        List<String> outputAppend = expandLines(player, snapshot, gui.getStringList("output.append-lore"), ph);
        output = items.style(output, null, null, outputAppend, null, null, null);
        if (outputSlot >= 0) {
            inventory.setItem(outputSlot, output);
            holder.getActions().remove(outputSlot);
        }

        List<Integer> materialSlots = snapshot.parseSlots(gui.getString("materials.slots", "20-24"), size);
        renderMaterials(player, inventory, holder, recipe, gui, materialSlots, ph, snapshot, context);

        renderMergedButton(player, inventory, holder, gui, snapshot, ph, "forge-button", "forge");
        renderMergedButton(player, inventory, holder, gui, snapshot, ph, "back-button", "back");

        player.openInventory(inventory);
    }

    private ItemStack buildRecipeIcon(Player player, Recipe recipe, YamlConfiguration gui,
                                      ConfigSnapshot snapshot, RenderContext context) {
        ItemRef ref = recipe.getDisplayItem() != null ? recipe.getDisplayItem() : recipe.getOutput();
        ItemStack generated = items.generate(player, ref, 1);
        ItemStack base = generated == null
                ? items.unavailableItem(snapshot.formatMessage("gui.unavailable-item",
                        Collections.singletonMap("item", String.valueOf(ref))))
                : generated;

        ItemStack outputForName = ref.equals(recipe.getOutput()) ? generated : items.generate(player, recipe.getOutput(), 1);
        Map<String, String> ph = recipePlaceholders(player, recipe, snapshot, context, outputForName);
        String displayName = formatRaw(player, snapshot, recipe.getDisplayName(), ph);

        List<String> recipeLore = expandLines(player, snapshot, recipe.getDisplayAppendLore(), ph);
        List<String> globalTemplate = gui.getStringList("recipe-icon.append-lore");
        List<String> combinedLore = new ArrayList<>(recipeLore.size() + globalTemplate.size() + recipe.getMaterials().size());
        combinedLore.addAll(recipeLore);
        for (String line : globalTemplate) {
            String trimmed = line == null ? "" : line.trim();
            if ("{materials}".equals(trimmed)) {
                combinedLore.addAll(buildMaterialLines(player, recipe, gui, snapshot, ph, context));
            } else if ("{currencies}".equals(trimmed)) {
                combinedLore.addAll(buildCurrencyLines(recipe, gui, snapshot, context));
            } else {
                combinedLore.add(applyPapi(player, snapshot, PlaceholderUtil.apply(line, ph)));
            }
        }
        return items.style(base, displayName, null, combinedLore, null, null, null);
    }

    private List<String> buildMaterialLines(Player player, Recipe recipe, YamlConfiguration gui,
                                            ConfigSnapshot snapshot, Map<String, String> basePh,
                                            RenderContext context) {
        List<RecipeMaterial> materials = recipe.getMaterials();
        if (materials.isEmpty()) {
            return Collections.singletonList(snapshot.getMessage("gui.no-materials"));
        }

        String format = gui.getString("recipe-icon.material-line",
                snapshot.getMessage("gui.material-line-default"));
        String enough = gui.getString("recipe-icon.material-enough",
                snapshot.getMessage("gui.status-enough-symbol"));
        String missing = gui.getString("recipe-icon.material-missing",
                snapshot.getMessage("gui.status-missing-symbol"));
        String unknownSymbol = snapshot.getMessage("gui.status-unknown-symbol");
        boolean showOwned = context.showOwnedMaterials;

        List<String> lines = new ArrayList<>(materials.size());
        for (RecipeMaterial material : materials) {
            int owned = showOwned ? context.count(material.getItem()) : -1;
            Map<String, String> ph = new LinkedHashMap<>(basePh);
            ph.put("required", String.valueOf(material.getAmount()));
            ph.put("owned", showOwned ? String.valueOf(owned) : "?");
            ph.put("missing", showOwned ? String.valueOf(Math.max(0, material.getAmount() - owned)) : "?");
            ph.put("status", showOwned ? (owned >= material.getAmount() ? enough : missing) : unknownSymbol);
            ph.put("material_name", context.materialName(material, null));
            lines.add(applyPapi(player, snapshot, PlaceholderUtil.apply(format, ph)));
        }
        return lines;
    }

    private List<String> buildCurrencyLines(Recipe recipe, YamlConfiguration gui,
                                            ConfigSnapshot snapshot, RenderContext context) {
        List<CurrencyCost> costs = recipe.getCosts();
        if (costs.isEmpty()) {
            return Collections.singletonList(snapshot.getMessage("gui.no-currencies"));
        }

        String defaultFormat = snapshot.getMessage("gui.currency-line-default");
        String format = gui.getString("recipe-icon.currency-line", defaultFormat);
        String enough = gui.getString("recipe-icon.material-enough",
                snapshot.getMessage("gui.status-enough-symbol"));
        String missing = gui.getString("recipe-icon.material-missing",
                snapshot.getMessage("gui.status-missing-symbol"));
        String notAvailable = snapshot.getMessage("values.not-available");

        List<String> lines = new ArrayList<>(costs.size());
        for (CurrencyCost cost : costs) {
            boolean avail = economy.isAvailable(cost.getProvider());
            double bal = (context.showBalance && avail) ? context.balance(cost) : 0D;
            Map<String, String> ph = new LinkedHashMap<>(6);
            ph.put("currency", cost.key());
            ph.put("cost", economy.format(cost));
            ph.put("balance", context.showBalance ? (avail ? economy.format(cost.getProvider(), cost.getCurrencyId(), bal) : notAvailable) : "-");
            ph.put("status", avail && bal + 1.0E-9D >= cost.getAmount() ? enough : missing);
            lines.add(PlaceholderUtil.apply(format, ph));
        }
        return lines;
    }

    private void renderMaterials(Player player, Inventory inventory, RecipeGuiHolder holder, Recipe recipe,
                                 MergedConfig gui, List<Integer> slots, Map<String, String> basePh,
                                 ConfigSnapshot snapshot, RenderContext context) {
        List<RecipeMaterial> materials = recipe.getMaterials();
        int count = Math.min(slots.size(), materials.size());
        for (int i = 0; i < count; i++) {
            RecipeMaterial material = materials.get(i);
            int owned = context.count(material.getItem());
            ItemStack stack = items.generate(player, material.getItem(), Math.min(64, material.getAmount()));

            Map<String, String> ph = new LinkedHashMap<>(basePh);
            ph.put("required", String.valueOf(material.getAmount()));
            ph.put("owned", String.valueOf(owned));
            ph.put("missing", String.valueOf(Math.max(0, material.getAmount() - owned)));
            ph.put("material_name", context.materialName(material, stack));
            ph.put("material-status", gui.getString(owned >= material.getAmount() ? "materials.enough" : "materials.missing",
                    owned >= material.getAmount()
                            ? snapshot.getMessage("gui.material-enough-default")
                            : snapshot.getMessage("gui.material-missing-default")));

            if (stack == null) {
                stack = items.unavailableItem(snapshot.formatMessage("gui.unavailable-material",
                        Collections.singletonMap("item", String.valueOf(material.getItem()))));
            }
            List<String> append = expandLines(player, snapshot, gui.getStringList("materials.append-lore"), ph);
            stack = items.style(stack, null, null, append, null, null, null);
            int slot = slots.get(i);
            inventory.setItem(slot, stack);
            holder.getActions().remove(slot);
        }
        if (materials.size() > slots.size() && snapshot.shouldWarn("recipe-material-overflow:" + recipe.getId())) {
            Map<String, String> warnPh = new LinkedHashMap<>(4);
            warnPh.put("recipe", recipe.getId());
            warnPh.put("count", String.valueOf(materials.size()));
            warnPh.put("capacity", String.valueOf(slots.size()));
            plugin.log(Level.WARNING, "log.recipe-material-overflow", warnPh);
        }
    }

    private Map<String, String> recipePlaceholders(Player player, Recipe recipe, ConfigSnapshot snapshot,
                                                   RenderContext context, ItemStack output) {
        Map<String, String> ph = new LinkedHashMap<>(12);
        String outputName = output == null
                ? recipe.getId()
                : ColorUtil.plainItemName(output, snapshot.getMessage("values.unknown-item"));
        ph.put("player", player.getName());
        ph.put("recipe", recipe.getId());
        ph.put("page", String.valueOf(recipe.getPage()));
        ph.put("priority", String.valueOf(recipe.getPriority()));
        ph.put("recipe_name", outputName);
        ph.put("output_name", outputName);

        String notAvailable = snapshot.getMessage("values.not-available");
        boolean vaultAvail = economy.isAvailable("vault");
        double vaultBal = vaultAvail ? context.vaultBalance() : 0D;
        ph.put("money", economy.format(recipe.getMoney()));
        ph.put("balance", context.showBalance ? (vaultAvail ? economy.format(vaultBal) : notAvailable) : "-");
        if (recipe.getMoney() <= 0D) {
            ph.put("money-status", snapshot.getMainGui().getString("recipe-icon.money-disabled",
                    snapshot.getMessage("gui.money-disabled-default")));
        } else if (vaultAvail && vaultBal + 1.0E-9D >= recipe.getMoney()) {
            ph.put("money-status", snapshot.getMainGui().getString("recipe-icon.money-enough",
                    snapshot.getMessage("gui.money-enough-default")));
        } else {
            ph.put("money-status", snapshot.getMainGui().getString("recipe-icon.money-missing",
                    snapshot.getMessage("gui.money-missing-default")));
        }

        if (recipe.getPoints() > 0D) {
            boolean ppAvail = economy.isAvailable("playerpoints");
            double ppBal = ppAvail ? context.pointsBalance() : 0D;
            ph.put("points", economy.format("playerpoints", "", recipe.getPoints()));
            ph.put("points-balance", context.showBalance ? (ppAvail ? economy.format("playerpoints", "", ppBal) : notAvailable) : "-");
            ph.put("points-status", ppAvail && ppBal + 1.0E-9D >= recipe.getPoints()
                    ? snapshot.getMainGui().getString("recipe-icon.points-enough",
                            snapshot.getMessage("gui.points-enough-default"))
                    : snapshot.getMainGui().getString("recipe-icon.points-missing",
                            snapshot.getMessage("gui.points-missing-default")));
        } else {
            ph.put("points", "0");
            ph.put("points-balance", "-");
            ph.put("points-status", "");
        }
        return ph;
    }

    private void renderMainCustomItems(Player player, Inventory inventory, MainGuiHolder holder,
                                       YamlConfiguration gui, ConfigSnapshot snapshot, Map<String, String> ph) {
        ConfigurationSection section = gui.getConfigurationSection("custom-items");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            String path = "custom-items." + key;
            ItemStack stack = buildConfigItem(player, gui, path, snapshot, ph);
            if (stack == null) continue;
            String action = gui.getString(path + ".action", "none");
            for (int slot : snapshot.parseSlots(gui.getString(path + ".slots", ""), inventory.getSize())) {
                inventory.setItem(slot, stack);
                putAction(holder.getActions(), slot, action);
            }
        }
    }

    private void renderMainNavigation(Player player, Inventory inventory, MainGuiHolder holder,
                                      YamlConfiguration gui, ConfigSnapshot snapshot, Map<String, String> ph,
                                      String path) {
        int slot = validSlot(gui.getInt(path + ".slot", -1), inventory.getSize());
        if (slot < 0) return;
        ItemStack stack = buildConfigItem(player, gui, path, snapshot, ph);
        if (stack != null) inventory.setItem(slot, stack);
        putAction(holder.getActions(), slot, gui.getString(path + ".action", "none"));
    }

    private void renderMergedCustomItems(Player player, Inventory inventory, RecipeGuiHolder holder,
                                         MergedConfig gui, ConfigSnapshot snapshot, Map<String, String> ph) {
        for (String key : gui.getKeys("custom-items")) {
            String path = "custom-items." + key;
            ItemStack stack = buildMergedItem(player, gui, path, snapshot, ph);
            if (stack == null) continue;
            String action = gui.getString(path + ".action", "none");
            for (int slot : snapshot.parseSlots(gui.getString(path + ".slots", ""), inventory.getSize())) {
                inventory.setItem(slot, stack);
                putAction(holder.getActions(), slot, action);
            }
        }
    }

    private void renderMergedButton(Player player, Inventory inventory, RecipeGuiHolder holder,
                                    MergedConfig gui, ConfigSnapshot snapshot, Map<String, String> ph,
                                    String path, String defaultAction) {
        int slot = validSlot(gui.getInt(path + ".slot", -1), inventory.getSize());
        if (slot < 0) return;
        ItemStack stack = buildMergedItem(player, gui, path, snapshot, ph);
        if (stack != null) inventory.setItem(slot, stack);
        putAction(holder.getActions(), slot, gui.getString(path + ".action", defaultAction));
    }

    private ItemStack buildConfigItem(Player player, YamlConfiguration gui, String path,
                                      ConfigSnapshot snapshot, Map<String, String> ph) {
        ItemRef ref = snapshot.parseItemRef(gui.getString(path + ".item", "minecraft:PAPER"));
        Integer legacyData = readLegacyData(gui, path);
        // Apply separate YAML data: to vanilla refs before resolve() so 1.13+ picks flattened color materials.
        if (legacyData != null && ref != null && "vanilla".equals(ref.getProvider())) {
            ref = new ItemRef("vanilla", MaterialCompat.withLegacyData(ref.getId(), legacyData));
            legacyData = null;
        }
        ItemStack base = items.generate(player, ref, 1);
        if (base == null) {
            base = items.unavailableItem(snapshot.formatMessage("gui.unavailable-gui-item",
                    Collections.singletonMap("item", String.valueOf(ref))));
        }
        List<String> replace = gui.contains(path + ".lore") ? expandLines(player, snapshot, gui.getStringList(path + ".lore"), ph) : null;
        List<String> append = gui.contains(path + ".append-lore") ? expandLines(player, snapshot, gui.getStringList(path + ".append-lore"), ph) : null;
        Integer model = gui.contains(path + ".custom-model-data") ? gui.getInt(path + ".custom-model-data") : null;
        String name = formatRaw(player, snapshot, gui.getString(path + ".name"), ph);
        return items.style(base, name, replace, append, model, legacyData, null);
    }

    private ItemStack buildMergedItem(Player player, MergedConfig gui, String path,
                                      ConfigSnapshot snapshot, Map<String, String> ph) {
        ItemRef ref = snapshot.parseItemRef(gui.getString(path + ".item", "minecraft:PAPER"));
        Integer legacyData = readLegacyData(gui, path);
        if (legacyData != null && ref != null && "vanilla".equals(ref.getProvider())) {
            ref = new ItemRef("vanilla", MaterialCompat.withLegacyData(ref.getId(), legacyData));
            legacyData = null;
        }
        ItemStack base = items.generate(player, ref, 1);
        if (base == null) {
            base = items.unavailableItem(snapshot.formatMessage("gui.unavailable-gui-item",
                    Collections.singletonMap("item", String.valueOf(ref))));
        }
        List<String> replace = gui.contains(path + ".lore") ? expandLines(player, snapshot, gui.getStringList(path + ".lore"), ph) : null;
        List<String> append = gui.contains(path + ".append-lore") ? expandLines(player, snapshot, gui.getStringList(path + ".append-lore"), ph) : null;
        Integer model = gui.contains(path + ".custom-model-data") ? gui.getInt(path + ".custom-model-data", 0) : null;
        String name = formatRaw(player, snapshot, gui.getString(path + ".name", null), ph);
        return items.style(base, name, replace, append, model, legacyData, null);
    }

    static Integer readLegacyData(YamlConfiguration gui, String path) {
        if (gui.contains(path + ".data")) return gui.getInt(path + ".data");
        if (gui.contains(path + ".durability")) return gui.getInt(path + ".durability");
        return null;
    }

    static Integer readLegacyData(MergedConfig gui, String path) {
        if (gui.contains(path + ".data")) return gui.getInt(path + ".data", 0);
        if (gui.contains(path + ".durability")) return gui.getInt(path + ".durability", 0);
        return null;
    }

    private static void putAction(Map<Integer, String> actions, int slot, String action) {
        if (action == null || action.isEmpty() || "none".equalsIgnoreCase(action)) {
            actions.remove(slot);
        } else {
            actions.put(slot, action);
        }
    }

    private String formatRaw(Player player, ConfigSnapshot snapshot, String raw, Map<String, String> ph) {
        if (raw == null || raw.isEmpty()) return raw;
        return applyPapi(player, snapshot, PlaceholderUtil.apply(raw, ph));
    }

    private List<String> expandLines(Player player, ConfigSnapshot snapshot, List<String> lines, Map<String, String> ph) {
        if (lines == null || lines.isEmpty()) return Collections.emptyList();
        List<String> out = new ArrayList<>(lines.size());
        for (String line : lines) {
            out.add(applyPapi(player, snapshot, PlaceholderUtil.apply(line, ph)));
        }
        return out;
    }

    private String formatText(Player player, ConfigSnapshot snapshot, String raw, Map<String, String> ph) {
        return ColorUtil.color(applyPapi(player, snapshot, PlaceholderUtil.apply(raw, ph)));
    }

    private String applyPapi(Player player, ConfigSnapshot snapshot, String text) {
        if (text == null || text.isEmpty() || !snapshot.isPlaceholdersEnabled()) return text;
        return placeholders.apply(player, text);
    }

    private static Map<String, String> pagePlaceholders(int page, int pages) {
        Map<String, String> ph = new LinkedHashMap<>(2);
        ph.put("page", String.valueOf(page));
        ph.put("pages", String.valueOf(pages));
        return ph;
    }

    private static int clampRows(int rows) { return Math.max(1, Math.min(6, rows)); }
    private static int validSlot(int slot, int size) { return slot >= 0 && slot < size ? slot : -1; }

    private final class RenderContext {
        private final Player player;
        private final ConfigSnapshot snapshot;
        private final ItemStack[] inventoryContents;
        private final Map<ItemRef, Integer> materialCounts = new HashMap<>(16);
        private final Map<ItemRef, String> materialNames = new HashMap<>(16);
        private final Map<String, Double> currencyBalances = new HashMap<>(4);
        private final boolean showBalance;
        private final boolean showOwnedMaterials;
        private boolean vaultLoaded;
        private double vaultBalance;
        private boolean pointsLoaded;
        private double pointsBalance;

        private RenderContext(Player player, ConfigSnapshot snapshot) {
            this.player = player;
            this.snapshot = snapshot;
            this.showOwnedMaterials = snapshot.isShowOwnedMaterials();
            this.showBalance = snapshot.isShowBalance();
            this.inventoryContents = this.showOwnedMaterials
                    ? InventoryCompat.getStorageContents(player.getInventory())
                    : new ItemStack[0];
        }

        private int count(ItemRef ref) {
            Integer cached = materialCounts.get(ref);
            if (cached != null) return cached;
            int value = items.count(inventoryContents, ref);
            materialCounts.put(ref, value);
            return value;
        }

        private String materialName(RecipeMaterial material, ItemStack generated) {
            if (material.getDisplayName() != null && !material.getDisplayName().isEmpty()) {
                return ColorUtil.color(material.getDisplayName());
            }
            ItemRef ref = material.getItem();
            String cached = materialNames.get(ref);
            if (cached != null) return cached;
            ItemStack stack = generated != null ? generated : items.generate(player, ref, 1);
            String resolved = stack == null
                    ? ref.toString()
                    : ColorUtil.plainItemName(stack, snapshot.getMessage("values.unknown-item"));
            materialNames.put(ref, resolved);
            return resolved;
        }

        private double vaultBalance() {
            if (!vaultLoaded) {
                vaultLoaded = true;
                vaultBalance = showBalance ? economy.balance(player, "vault", "") : 0D;
            }
            return vaultBalance;
        }

        private double pointsBalance() {
            if (!pointsLoaded) {
                pointsLoaded = true;
                pointsBalance = showBalance ? economy.balance(player, "playerpoints", "") : 0D;
            }
            return pointsBalance;
        }

        private double balance(CurrencyCost cost) {
            if ("vault".equals(cost.getProvider())) return vaultBalance();
            if ("playerpoints".equals(cost.getProvider())) return pointsBalance();
            String key = cost.key();
            Double cached = currencyBalances.get(key);
            if (cached != null) return cached;
            double value = economy.balance(player, cost);
            currencyBalances.put(key, value);
            return value;
        }
    }
}
