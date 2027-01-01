package shitbotteam.forge.config;

import shitbotteam.forge.model.CurrencyCost;
import shitbotteam.forge.model.ItemRef;
import shitbotteam.forge.model.Recipe;
import shitbotteam.forge.model.RecipeMaterial;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Disk loader designed to run cleanly off the main thread.
 * Uses UTF-8 read + loadFromString so Chinese YAML works uniformly on MC 1.7.10 - 26.3.
 */
public final class ConfigManager {
    public static final String DEFAULT_LANG = "zh_CN";
    private static final Pattern SAFE_LANG_CODE = Pattern.compile("[A-Za-z0-9_-]+");
    private static final String[] BUNDLED_LANGS = {"zh_CN", "en_US"};
    private static final Map<String, List<String>> DEFAULT_PREFIXES = buildDefaultPrefixes();

    private final JavaPlugin plugin;
    private final Logger logger;

    public ConfigManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.logger = plugin.getLogger();
    }

    public void ensureDefaults() {
        saveIfMissing("config.yml");
        for (String lang : BUNDLED_LANGS) {
            saveIfMissing("lang/" + lang + ".yml");
        }
        saveIfMissing("gui/main.yml");
        saveIfMissing("gui/forge-default.yml");
        saveIfMissing("recipes/normal_upgrade_8.yml");
        saveIfMissing("recipe-guis/normal_upgrade_8.yml");
        File root = plugin.getDataFolder();
        new File(root, "lang").mkdirs();
        new File(root, "recipes").mkdirs();
        new File(root, "recipe-guis").mkdirs();
        new File(root, "gui").mkdirs();
    }

    private void saveIfMissing(String resource) {
        File out = new File(plugin.getDataFolder(), resource);
        if (!out.exists()) plugin.saveResource(resource, false);
    }

    public ConfigSnapshot loadFromDisk() {
        File root = plugin.getDataFolder();
        YamlConfiguration config = loadYamlUtf8(new File(root, "config.yml"));
        String requestedLang = config.getString("settings.lang", DEFAULT_LANG);
        LanguageBundle languageBundle = loadMessages(root, requestedLang, logger);
        YamlConfiguration mainGui = loadYamlUtf8(new File(root, "gui/main.yml"));
        YamlConfiguration forgeDefault = loadYamlUtf8(new File(root, "gui/forge-default.yml"));

        Map<String, List<String>> prefixes = loadProviderPrefixes(config);
        boolean pageDebug = config.getBoolean("page-debug.enabled", false);

        Map<String, Recipe> recipes = new LinkedHashMap<>();
        Map<String, String> recipeSources = new HashMap<>();
        File recipeDir = new File(root, "recipes");
        File[] recipeFiles = recipeDir.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".yml"));
        if (recipeFiles != null) {
            Arrays.sort(recipeFiles, Comparator.comparing(File::getName));
            for (File file : recipeFiles) {
                YamlConfiguration yaml = loadYamlUtf8(file);
                Recipe recipe = parseRecipe(file, yaml, prefixes);
                if (recipe == null) continue;

                Recipe previous = recipes.put(recipe.getId(), recipe);
                String previousSource = recipeSources.put(recipe.getId(), file.getName());
                if (previous != null) {
                    logger.warning("[PageDebug] 检测到重复配方 ID '" + recipe.getId()
                            + "'：" + previousSource + " 被 " + file.getName() + " 覆盖。");
                }
                if (pageDebug) {
                    logger.info("[PageDebug] " + file.getName()
                            + " -> id='" + recipe.getId() + "', enabled=" + recipe.isEnabled()
                            + ", page=" + recipe.getPage() + ", priority=" + recipe.getPriority());
                }
            }
        }
        if (pageDebug) logPageSummary(recipes);

        Map<String, YamlConfiguration> recipeGuis = new HashMap<>();
        File guiDir = new File(root, "recipe-guis");
        File[] guiFiles = guiDir.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".yml"));
        if (guiFiles != null) {
            for (File file : guiFiles) {
                recipeGuis.put(file.getName(), loadYamlUtf8(file));
            }
        }

        return new ConfigSnapshot(config, languageBundle.messages, mainGui, forgeDefault,
                recipeGuis, recipes, prefixes, languageBundle.language);
    }

    static LanguageBundle loadMessages(File root, String rawLang, Logger logger) {
        String sanitized = sanitizeLangCode(rawLang);
        File langDir = new File(root, "lang");
        File activeFile = resolveLanguageFile(langDir, sanitized);
        String activeLang = sanitized;

        if (activeFile == null) {
            YamlConfiguration bundledRequested = loadBundledLanguage(sanitized, logger);
            if (!bundledRequested.getKeys(false).isEmpty()) {
                activeLang = canonicalBundledLang(sanitized);
            } else {
                if (logger != null) {
                    logger.warning("未找到语言文件 lang/" + sanitized + ".yml，已回退到 " + DEFAULT_LANG + "。");
                }
                activeLang = DEFAULT_LANG;
                activeFile = resolveLanguageFile(langDir, DEFAULT_LANG);
            }
        } else {
            activeLang = stripExtension(activeFile.getName());
        }

        YamlConfiguration messages = activeFile != null ? loadYamlUtf8(activeFile, logger) : new YamlConfiguration();
        mergeMissingKeys(messages, loadBundledLanguage(activeLang, logger));

        File legacyFile = new File(root, "messages.yml");
        if (legacyFile.isFile()) {
            if (logger != null) {
                logger.warning("检测到旧版 messages.yml；语言文件已迁移到 lang/<lang>.yml，messages.yml 仅作为缺失键兜底。");
            }
            mergeMissingKeys(messages, loadYamlUtf8(legacyFile, logger));
        }

        if (!DEFAULT_LANG.equalsIgnoreCase(activeLang)) {
            mergeMissingKeys(messages, loadBundledLanguage(DEFAULT_LANG, logger));
        }
        return new LanguageBundle(activeLang, messages);
    }

    public static String sanitizeLangCode(String rawLang) {
        if (rawLang == null) return DEFAULT_LANG;
        String value = rawLang.trim();
        if (value.toLowerCase(Locale.ROOT).endsWith(".yml")) {
            value = value.substring(0, value.length() - 4).trim();
        }
        value = value.replace('-', '_');
        if (value.isEmpty() || !SAFE_LANG_CODE.matcher(value).matches()) {
            return DEFAULT_LANG;
        }
        return value;
    }

    public static File resolveLanguageFile(File langDir, String rawLang) {
        if (langDir == null || !langDir.isDirectory()) return null;
        String code = sanitizeLangCode(rawLang);
        String exactName = code + ".yml";
        String targetName = exactName.toLowerCase(Locale.ROOT);
        File[] files = langDir.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".yml"));
        if (files != null) {
            File caseInsensitive = null;
            for (File file : files) {
                if (!file.isFile()) continue;
                String name = file.getName();
                if (name.equals(exactName)) return file;
                if (caseInsensitive == null && name.toLowerCase(Locale.ROOT).equals(targetName)) {
                    caseInsensitive = file;
                }
            }
            if (caseInsensitive != null) return caseInsensitive;
        }
        File exact = new File(langDir, exactName);
        return exact.isFile() ? exact : null;
    }

    public static void mergeMissingKeys(YamlConfiguration target, YamlConfiguration fallback) {
        if (target == null || fallback == null) return;
        for (String key : fallback.getKeys(true)) {
            if (fallback.isConfigurationSection(key)) continue;
            if (!target.contains(key)) {
                target.set(key, fallback.get(key));
            }
        }
    }

    private static String canonicalBundledLang(String code) {
        for (String bundled : BUNDLED_LANGS) {
            if (bundled.equalsIgnoreCase(code)) return bundled;
        }
        return code;
    }

    private static YamlConfiguration loadBundledLanguage(String code, Logger logger) {
        String canonical = canonicalBundledLang(code);
        return loadYamlResource("lang/" + canonical + ".yml", logger);
    }

    static YamlConfiguration loadYamlResource(String resourcePath, Logger logger) {
        YamlConfiguration yaml = new YamlConfiguration();
        ClassLoader loader = ConfigManager.class.getClassLoader();
        try (InputStream in = loader == null ? null : loader.getResourceAsStream(resourcePath)) {
            if (in == null) return yaml;
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int read;
            while ((read = in.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
            }
            loadYamlStringUtf8(yaml, buffer.toByteArray());
        } catch (IOException | InvalidConfigurationException e) {
            if (logger != null) {
                logger.warning("读取内置资源失败 " + resourcePath + ": " + e.getMessage());
            }
        }
        return yaml;
    }

    public YamlConfiguration loadYamlUtf8(File file) {
        return loadYamlUtf8(file, logger);
    }

    public static YamlConfiguration loadYamlUtf8(File file, Logger logger) {
        YamlConfiguration yaml = new YamlConfiguration();
        if (file == null || !file.isFile()) return yaml;
        try {
            byte[] bytes = Files.readAllBytes(file.toPath());
            loadYamlStringUtf8(yaml, bytes);
        } catch (IOException | InvalidConfigurationException e) {
            if (logger != null) {
                logger.warning("读取配置失败 " + file.getName() + ": " + e.getMessage());
            }
        }
        return yaml;
    }

    private static void loadYamlStringUtf8(YamlConfiguration yaml, byte[] bytes) throws InvalidConfigurationException {
        String content = new String(bytes, StandardCharsets.UTF_8);
        if (!content.isEmpty() && content.charAt(0) == '\uFEFF') {
            content = content.substring(1);
        }
        yaml.loadFromString(content);
    }

    static final class LanguageBundle {
        final String language;
        final YamlConfiguration messages;

        LanguageBundle(String language, YamlConfiguration messages) {
            this.language = language;
            this.messages = messages;
        }
    }

    private Recipe parseRecipe(File file, YamlConfiguration yaml, Map<String, List<String>> prefixes) {
        String idRaw = yaml.getString("id", stripExtension(file.getName()));
        String id = idRaw == null ? stripExtension(file.getName()) : idRaw.trim();
        if (id.isEmpty()) return null;

        ItemRef output = parseItemRef(yaml.getString("output.item", ""), prefixes);
        if (output == null) {
            logger.warning("跳过配方 " + id + ": output.item 无效");
            return null;
        }

        List<RecipeMaterial> materials = new ArrayList<>();
        for (Map<?, ?> raw : yaml.getMapList("materials")) {
            Object itemObj = raw.get("item");
            if (itemObj == null) continue;
            ItemRef ref = parseItemRef(String.valueOf(itemObj), prefixes);
            if (ref == null) continue;
            int amount = asInt(raw.get("amount"), 1);
            String displayName = raw.get("display-name") == null ? null : String.valueOf(raw.get("display-name"));
            materials.add(new RecipeMaterial(ref, amount, displayName));
        }

        List<CurrencyCost> costs = parseCosts(yaml);

        ItemRef display = null;
        String displayRaw = yaml.getString("display.item");
        if (displayRaw != null && !displayRaw.trim().isEmpty()) {
            display = parseItemRef(displayRaw, prefixes);
        }

        int page = Math.max(1, yaml.getInt("page", 1));
        int priority = yaml.contains("priority") ? yaml.getInt("priority", 0) : yaml.getInt("sort", 0);

        return new Recipe(
                id,
                yaml.getBoolean("enabled", true),
                page,
                priority,
                yaml.getString("permission", ""),
                output,
                Math.max(1, yaml.getInt("output.amount", 1)),
                costs,
                materials,
                display,
                yaml.getString("display.name"),
                yaml.getStringList("display.append-lore"),
                yaml.getString("gui-file", id + ".yml"),
                yaml.getString("sound.success", ""),
                yaml.getString("sound.fail", "")
        );
    }

    private static List<CurrencyCost> parseCosts(YamlConfiguration yaml) {
        List<CurrencyCost> costs = new ArrayList<>();
        double money = yaml.getDouble("cost.money", 0D);
        if (money > 0D) costs.add(new CurrencyCost("vault", "", money));

        double points = yaml.getDouble("cost.points", 0D);
        if (points > 0D) costs.add(new CurrencyCost("playerpoints", "", points));

        ConfigurationSection section = yaml.getConfigurationSection("cost.currencies");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                double value = section.getDouble(key, 0D);
                if (value <= 0D) continue;
                int colon = key.indexOf(':');
                if (colon > 0) {
                    costs.add(new CurrencyCost(key.substring(0, colon), key.substring(colon + 1), value));
                } else {
                    costs.add(new CurrencyCost(key, "", value));
                }
            }
        }
        return costs;
    }

    private void logPageSummary(Map<String, Recipe> recipes) {
        Map<Integer, List<Recipe>> byPage = new TreeMap<>();
        int enabledCount = 0;
        int disabledCount = 0;
        int highestPage = 1;

        for (Recipe recipe : recipes.values()) {
            if (!recipe.isEnabled()) {
                disabledCount++;
                continue;
            }
            enabledCount++;
            highestPage = Math.max(highestPage, recipe.getPage());
            byPage.computeIfAbsent(recipe.getPage(), ignored -> new ArrayList<>()).add(recipe);
        }
        logger.info("[PageDebug] 配方汇总：有效=" + enabledCount
                + ", 禁用=" + disabledCount + ", 最高 page=" + highestPage);

        for (Map.Entry<Integer, List<Recipe>> entry : byPage.entrySet()) {
            List<Recipe> pageRecipes = entry.getValue();
            pageRecipes.sort(Comparator.comparingInt(Recipe::getPriority).thenComparing(Recipe::getId));
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < pageRecipes.size(); i++) {
                if (i > 0) names.append(", ");
                Recipe r = pageRecipes.get(i);
                names.append(r.getId()).append("(p=").append(r.getPriority()).append(')');
            }
            logger.info("[PageDebug] page " + entry.getKey() + ": " + pageRecipes.size() + " 个 -> " + names);
        }
    }

    public static Map<String, List<String>> loadProviderPrefixes(YamlConfiguration config) {
        Map<String, List<String>> map = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : DEFAULT_PREFIXES.entrySet()) {
            String key = "providers." + entry.getKey() + "-prefixes";
            List<String> configured = config == null ? Collections.emptyList() : config.getStringList(key);
            List<String> merged = (configured == null || configured.isEmpty())
                    ? entry.getValue()
                    : Collections.unmodifiableList(new ArrayList<>(configured));
            map.put(entry.getKey(), merged);
        }
        return map;
    }

    public static ItemRef parseItemRef(String raw, Map<String, List<String>> configuredPrefixes) {
        if (raw == null) return null;
        String value = raw.trim();
        if (value.isEmpty()) return null;

        if (configuredPrefixes != null) {
            ItemRef matched = matchAnyPrefix(value, configuredPrefixes);
            if (matched != null) return matched == EMPTY_REF ? null : matched;
        }
        // Fallback defaults keep old configs working even if prefixes are removed from config.yml.
        ItemRef matched = matchAnyPrefix(value, DEFAULT_PREFIXES);
        if (matched != null) return matched == EMPTY_REF ? null : matched;
        return new ItemRef("vanilla", value);
    }

    public static ItemRef parseItemRef(String raw) {
        return parseItemRef(raw, DEFAULT_PREFIXES);
    }

    private static final ItemRef EMPTY_REF = new ItemRef("", "");

    private static ItemRef matchAnyPrefix(String value, Map<String, List<String>> map) {
        for (Map.Entry<String, List<String>> entry : map.entrySet()) {
            List<String> prefixes = entry.getValue();
            if (prefixes == null) continue;
            for (String prefix : prefixes) {
                if (prefix != null && !prefix.isEmpty() && value.startsWith(prefix)) {
                    String id = value.substring(prefix.length()).trim();
                    return id.isEmpty() ? EMPTY_REF : new ItemRef(entry.getKey(), id);
                }
            }
        }
        return null;
    }

    private static Map<String, List<String>> buildDefaultPrefixes() {
        Map<String, List<String>> map = new LinkedHashMap<>();
        map.put("mythicmobs", Arrays.asList("mm:", "mm-"));
        map.put("neigeitems", Arrays.asList("ni:", "ni-"));
        map.put("itemsadder", Arrays.asList("ia:", "itemsadder:"));
        map.put("oraxen", Arrays.asList("ox:", "oraxen:"));
        map.put("nexo", Arrays.asList("nx:", "nexo:"));
        map.put("mmoitems", Arrays.asList("mmo:", "mmoitems:"));
        map.put("craftengine", Arrays.asList("ce:", "craftengine:"));
        map.put("sxitem", Arrays.asList("sxi:", "sxitem:"));
        map.put("vanilla", Arrays.asList("minecraft:", "mc:"));
        return Collections.unmodifiableMap(map);
    }

    private static int asInt(Object value, int def) {
        if (value instanceof Number) return ((Number) value).intValue();
        if (value == null) return def;
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException ignored) {
            return def;
        }
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }
}
