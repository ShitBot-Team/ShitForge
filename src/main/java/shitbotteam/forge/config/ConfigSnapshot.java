package shitbotteam.forge.config;

import shitbotteam.forge.model.ItemRef;
import shitbotteam.forge.model.Recipe;
import shitbotteam.forge.util.PlaceholderUtil;
import shitbotteam.forge.util.SlotParser;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Immutable configuration snapshot swapped atomically after async reload.
 * Also hosts per-snapshot caches that are automatically invalidated on reload.
 */
public final class ConfigSnapshot {
    private static final YamlConfiguration EMPTY_GUI = new YamlConfiguration();
    private static final ItemRef NULL_REF = new ItemRef("", "");

    private final YamlConfiguration config;
    private final YamlConfiguration messages;
    private final YamlConfiguration mainGui;
    private final YamlConfiguration forgeDefault;
    private final Map<String, YamlConfiguration> recipeGuis;
    private final Map<String, Recipe> recipesById;
    private final List<Recipe> sortedRecipes;
    private final Map<Integer, List<Recipe>> recipesByPage;
    private final int maxPage;
    private final boolean requireEmptySlot;
    private final boolean transactionLock;
    private final boolean showOwnedMaterials;
    private final boolean showBalance;
    private final boolean asyncReload;
    private final boolean auditLogEnabled;
    private final boolean placeholdersEnabled;
    private final String language;
    private final String prefix;
    private final Map<String, List<String>> providerPrefixes;

    private final Map<String, List<Integer>> slotCache = new ConcurrentHashMap<>();
    private final Map<String, ItemRef> itemRefCache = new ConcurrentHashMap<>();
    private final Set<String> emittedWarnings = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

    public ConfigSnapshot(YamlConfiguration config,
                          YamlConfiguration messages,
                          YamlConfiguration mainGui,
                          YamlConfiguration forgeDefault,
                          Map<String, YamlConfiguration> recipeGuis,
                          Map<String, Recipe> recipesById,
                          Map<String, List<String>> providerPrefixes) {
        this(config, messages, mainGui, forgeDefault, recipeGuis, recipesById, providerPrefixes,
                ConfigManager.sanitizeLangCode(config == null ? null : config.getString("settings.lang", ConfigManager.DEFAULT_LANG)));
    }

    public ConfigSnapshot(YamlConfiguration config,
                          YamlConfiguration messages,
                          YamlConfiguration mainGui,
                          YamlConfiguration forgeDefault,
                          Map<String, YamlConfiguration> recipeGuis,
                          Map<String, Recipe> recipesById,
                          Map<String, List<String>> providerPrefixes,
                          String language) {
        this.config = config;
        this.messages = messages;
        this.mainGui = mainGui;
        this.forgeDefault = forgeDefault;
        this.recipeGuis = Collections.unmodifiableMap(new HashMap<>(recipeGuis));
        this.recipesById = Collections.unmodifiableMap(new LinkedHashMap<>(recipesById));
        this.providerPrefixes = Collections.unmodifiableMap(new LinkedHashMap<>(providerPrefixes));

        this.requireEmptySlot = config.getBoolean("settings.require-empty-slot", true);
        this.transactionLock = config.getBoolean("settings.transaction-lock", true);
        this.showOwnedMaterials = config.getBoolean("settings.show-owned-materials", true);
        this.showBalance = config.getBoolean("settings.show-balance", true);
        this.asyncReload = config.getBoolean("reload.async", true);
        this.auditLogEnabled = config.getBoolean("audit-log.enabled", true);
        this.placeholdersEnabled = config.getBoolean("hooks.placeholderapi", true);
        this.language = ConfigManager.sanitizeLangCode(language);
        this.prefix = messages.getString("prefix", "");

        List<Recipe> enabled = new ArrayList<>();
        for (Recipe recipe : recipesById.values()) {
            if (recipe.isEnabled()) enabled.add(recipe);
        }
        enabled.sort(Comparator.comparingInt(Recipe::getPage)
                .thenComparingInt(Recipe::getPriority)
                .thenComparing(Recipe::getId));
        this.sortedRecipes = Collections.unmodifiableList(enabled);

        Map<Integer, List<Recipe>> byPage = new LinkedHashMap<>();
        int highestPage = 1;
        for (Recipe recipe : enabled) {
            highestPage = Math.max(highestPage, recipe.getPage());
            byPage.computeIfAbsent(recipe.getPage(), ignored -> new ArrayList<>()).add(recipe);
        }
        Map<Integer, List<Recipe>> immutableByPage = new LinkedHashMap<>();
        for (Map.Entry<Integer, List<Recipe>> entry : byPage.entrySet()) {
            immutableByPage.put(entry.getKey(), Collections.unmodifiableList(entry.getValue()));
        }
        this.recipesByPage = Collections.unmodifiableMap(immutableByPage);
        this.maxPage = highestPage;
    }

    public YamlConfiguration getConfig() { return config; }
    public YamlConfiguration getMessages() { return messages; }
    public YamlConfiguration getMainGui() { return mainGui; }
    public YamlConfiguration getForgeDefault() { return forgeDefault; }
    public Map<String, YamlConfiguration> getRecipeGuis() { return recipeGuis; }
    public Map<String, Recipe> getRecipesById() { return recipesById; }
    public List<Recipe> getSortedRecipes() { return sortedRecipes; }
    public int getMaxPage() { return maxPage; }
    public boolean isRequireEmptySlot() { return requireEmptySlot; }
    public boolean isTransactionLock() { return transactionLock; }
    public boolean isShowOwnedMaterials() { return showOwnedMaterials; }
    public boolean isShowBalance() { return showBalance; }
    public boolean isAsyncReload() { return asyncReload; }
    public boolean isAuditLogEnabled() { return auditLogEnabled; }
    public boolean isPlaceholdersEnabled() { return placeholdersEnabled; }
    public String getLanguage() { return language; }
    public String getPrefix() { return prefix; }

    public String getMessage(String key) {
        return getMessage(key, key);
    }

    public String getMessage(String key, String fallback) {
        if (messages.isList(key)) {
            return String.join("\n", messages.getStringList(key));
        }
        String value = messages.getString(key);
        return value != null ? value : fallback;
    }

    public List<String> getMessageLines(String key) {
        if (messages.isList(key)) {
            return Collections.unmodifiableList(new ArrayList<>(messages.getStringList(key)));
        }
        String value = messages.getString(key);
        if (value != null) {
            return splitLines(value);
        }
        if ("missing-message".equals(key)) {
            return Collections.singletonList(key);
        }
        Map<String, String> ph = Collections.singletonMap("key", key);
        if (messages.isList("missing-message")) {
            return applyToLines(messages.getStringList("missing-message"), ph);
        }
        String missing = messages.getString("missing-message");
        if (missing != null) {
            return applyToLines(splitLines(missing), ph);
        }
        return Collections.singletonList(key);
    }

    public String formatMessage(String key, Map<String, String> placeholders) {
        return PlaceholderUtil.apply(getMessage(key), placeholders);
    }

    public String formatMessage(String key, Map<String, String> placeholders, String fallback) {
        return PlaceholderUtil.apply(getMessage(key, fallback), placeholders);
    }

    public List<String> formatMessageLines(String key, Map<String, String> placeholders) {
        return applyToLines(getMessageLines(key), placeholders);
    }

    private static List<String> splitLines(String text) {
        if (text.indexOf('\n') < 0) return Collections.singletonList(text);
        String[] parts = text.split("\r?\n", -1);
        List<String> out = new ArrayList<>(parts.length);
        Collections.addAll(out, parts);
        return Collections.unmodifiableList(out);
    }

    private static List<String> applyToLines(List<String> lines, Map<String, String> placeholders) {
        if (lines.isEmpty()) return Collections.emptyList();
        List<String> out = new ArrayList<>(lines.size());
        for (String line : lines) {
            out.add(PlaceholderUtil.apply(line, placeholders));
        }
        return Collections.unmodifiableList(out);
    }

    public List<Recipe> getRecipesForPage(int page) {
        List<Recipe> recipes = recipesByPage.get(page);
        return recipes == null ? Collections.emptyList() : recipes;
    }

    public Recipe getRecipe(String id) {
        return id == null ? null : recipesById.get(id);
    }

    public YamlConfiguration getRecipeGui(Recipe recipe) {
        if (recipe == null) return EMPTY_GUI;
        String file = recipe.getGuiFile();
        YamlConfiguration gui = recipeGuis.get(file);
        if (gui == null && file != null && !file.toLowerCase(java.util.Locale.ROOT).endsWith(".yml")) {
            gui = recipeGuis.get(file + ".yml");
        }
        return gui == null ? EMPTY_GUI : gui;
    }

    public List<Integer> parseSlots(String expression, int inventorySize) {
        String raw = expression == null ? "" : expression;
        String key = inventorySize + "\n" + raw;
        List<Integer> cached = slotCache.get(key);
        if (cached != null) return cached;
        List<Integer> parsed = SlotParser.parse(raw, inventorySize);
        List<Integer> previous = slotCache.putIfAbsent(key, parsed);
        return previous == null ? parsed : previous;
    }

    public ItemRef parseItemRef(String raw) {
        String key = raw == null ? "" : raw;
        ItemRef cached = itemRefCache.get(key);
        if (cached != null) return cached == NULL_REF ? null : cached;
        ItemRef parsed = ConfigManager.parseItemRef(raw, providerPrefixes);
        itemRefCache.putIfAbsent(key, parsed == null ? NULL_REF : parsed);
        return parsed;
    }

    public boolean shouldWarn(String key) {
        return emittedWarnings.add(key);
    }
}
