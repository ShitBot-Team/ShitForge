package shitbotteam.forge.config;

import shitbotteam.forge.model.ItemRef;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.ArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ConfigManagerTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void parseItemRefSupportsAllDefaultPrefixesAndBareVanilla() {
        assertItemRef("mythicmobs", "FlameBlade", ConfigManager.parseItemRef("mm:FlameBlade"));
        assertItemRef("mythicmobs", "FlameBlade", ConfigManager.parseItemRef("mm-FlameBlade"));
        assertItemRef("neigeitems", "DragonCore", ConfigManager.parseItemRef("ni:DragonCore"));
        assertItemRef("neigeitems", "DragonCore", ConfigManager.parseItemRef("ni-DragonCore"));
        assertItemRef("itemsadder", "custom:ruby", ConfigManager.parseItemRef("ia:custom:ruby"));
        assertItemRef("itemsadder", "custom:ruby", ConfigManager.parseItemRef("itemsadder:custom:ruby"));
        assertItemRef("oraxen", "mythril_sword", ConfigManager.parseItemRef("ox:mythril_sword"));
        assertItemRef("oraxen", "mythril_sword", ConfigManager.parseItemRef("oraxen:mythril_sword"));
        assertItemRef("nexo", "ember_axe", ConfigManager.parseItemRef("nx:ember_axe"));
        assertItemRef("nexo", "ember_axe", ConfigManager.parseItemRef("nexo:ember_axe"));
        assertItemRef("mmoitems", "SWORD:EXCALIBUR", ConfigManager.parseItemRef("mmo:SWORD:EXCALIBUR"));
        assertItemRef("mmoitems", "SWORD:EXCALIBUR", ConfigManager.parseItemRef("mmoitems:SWORD:EXCALIBUR"));
        assertItemRef("craftengine", "jade_gem", ConfigManager.parseItemRef("ce:jade_gem"));
        assertItemRef("craftengine", "jade_gem", ConfigManager.parseItemRef("craftengine:jade_gem"));
        assertItemRef("sxitem", "frost_bow", ConfigManager.parseItemRef("sxi:frost_bow"));
        assertItemRef("sxitem", "frost_bow", ConfigManager.parseItemRef("sxitem:frost_bow"));
        assertItemRef("vanilla", "diamond_sword", ConfigManager.parseItemRef("minecraft:diamond_sword"));
        assertItemRef("vanilla", "IRON_INGOT", ConfigManager.parseItemRef("mc:IRON_INGOT"));
        assertItemRef("vanilla", "DIAMOND_SWORD", ConfigManager.parseItemRef("DIAMOND_SWORD"));
    }

    @Test
    public void parseItemRefTrimsWhitespace() {
        assertItemRef("mythicmobs", "FlameBlade", ConfigManager.parseItemRef("  mm:  FlameBlade  "));
        assertItemRef("mythicmobs", "DragonBlade", ConfigManager.parseItemRef("\tmm-  DragonBlade\n"));
        assertItemRef("itemsadder", "ns:item", ConfigManager.parseItemRef("  ia: ns:item  "));
        assertItemRef("vanilla", "DIAMOND", ConfigManager.parseItemRef("  DIAMOND  "));
    }

    @Test
    public void parseItemRefReturnsNullForEmptyNullOrPrefixOnly() {
        assertNull(ConfigManager.parseItemRef(null));
        assertNull(ConfigManager.parseItemRef(""));
        assertNull(ConfigManager.parseItemRef("   "));
        assertNull(ConfigManager.parseItemRef("mm:"));
        assertNull(ConfigManager.parseItemRef("mm-   "));
        assertNull(ConfigManager.parseItemRef("ni:"));
        assertNull(ConfigManager.parseItemRef("itemsadder:"));
        assertNull(ConfigManager.parseItemRef("oraxen:  "));
        assertNull(ConfigManager.parseItemRef("nexo:"));
        assertNull(ConfigManager.parseItemRef("mmoitems:"));
        assertNull(ConfigManager.parseItemRef("craftengine:"));
        assertNull(ConfigManager.parseItemRef("sxitem:"));
        assertNull(ConfigManager.parseItemRef("minecraft:"));
        assertNull(ConfigManager.parseItemRef("mc:   "));
    }

    @Test
    public void parseItemRefSupportsCustomConfiguredPrefixesWithDefaultFallback() {
        Map<String, List<String>> custom = new LinkedHashMap<>();
        custom.put("mythicmobs", Arrays.asList("custommm:", "mythic:"));
        custom.put("customplugin", Collections.singletonList("cp:"));

        assertItemRef("mythicmobs", "BossSword", ConfigManager.parseItemRef("custommm:BossSword", custom));
        assertItemRef("mythicmobs", "BossSword", ConfigManager.parseItemRef("mythic: BossSword", custom));
        assertItemRef("customplugin", "Relic", ConfigManager.parseItemRef("cp:Relic", custom));
        assertNull(ConfigManager.parseItemRef("custommm:   ", custom));

        // Default prefixes remain available as fallback when not listed in custom map.
        assertItemRef("mythicmobs", "OldBlade", ConfigManager.parseItemRef("mm:OldBlade", custom));
        assertItemRef("itemsadder", "ruby", ConfigManager.parseItemRef("ia:ruby", custom));
        assertItemRef("vanilla", "GOLD_INGOT", ConfigManager.parseItemRef("GOLD_INGOT", null));
    }

    @Test
    public void loadProviderPrefixesOverridesConfiguredEntriesAndKeepsDefaults() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("providers.mythicmobs-prefixes", Arrays.asList("my_mm:", "boss:"));
        config.set("providers.itemsadder-prefixes", Collections.<String>emptyList());

        Map<String, List<String>> prefixes = ConfigManager.loadProviderPrefixes(config);
        assertEquals(Arrays.asList("my_mm:", "boss:"), prefixes.get("mythicmobs"));
        assertEquals(Arrays.asList("ia:", "itemsadder:"), prefixes.get("itemsadder"));
        assertItemRef("mythicmobs", "TitanAxe", ConfigManager.parseItemRef("boss:TitanAxe", prefixes));
    }

    @Test
    public void loadYamlUtf8ReadsChineseYamlWithoutBom() throws Exception {
        String content = "id: normal_upgrade_8\n"
                + "display:\n"
                + "  name: '&6神铸长剑'\n"
                + "  append-lore:\n"
                + "    - '&7锻造所需材料：龙晶'\n"
                + "    - '&a点击开始锻造'\n";
        File file = tempFolder.newFile("chinese_no_bom.yml");
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));

        YamlConfiguration yaml = ConfigManager.loadYamlUtf8(file, Logger.getLogger("ConfigManagerTest"));

        assertEquals("normal_upgrade_8", yaml.getString("id"));
        assertEquals("&6神铸长剑", yaml.getString("display.name"));
        assertEquals(Arrays.asList("&7锻造所需材料：龙晶", "&a点击开始锻造"),
                yaml.getStringList("display.append-lore"));
    }

    @Test
    public void loadYamlUtf8ReadsChineseYamlWithUtf8Bom() throws Exception {
        String content = "id: bom_recipe\n"
                + "display:\n"
                + "  name: '&c烈焰战斧'\n"
                + "  append-lore:\n"
                + "    - '&e包含 UTF-8 BOM'\n";
        File file = tempFolder.newFile("chinese_with_bom.yml");
        writeWithUtf8Bom(file, content);

        YamlConfiguration yaml = ConfigManager.loadYamlUtf8(file, Logger.getLogger("ConfigManagerTest"));

        assertEquals("bom_recipe", yaml.getString("id"));
        assertEquals("&c烈焰战斧", yaml.getString("display.name"));
        assertEquals(Collections.singletonList("&e包含 UTF-8 BOM"),
                yaml.getStringList("display.append-lore"));
    }

    @Test
    public void loadYamlUtf8ReturnsEmptyYamlForMissingNullOrInvalidFile() throws Exception {
        Logger logger = Logger.getLogger("ConfigManagerTest");

        assertTrue(ConfigManager.loadYamlUtf8(null, logger).getKeys(false).isEmpty());
        assertTrue(ConfigManager.loadYamlUtf8(new File(tempFolder.getRoot(), "missing.yml"), logger).getKeys(false).isEmpty());

        File invalid = tempFolder.newFile("invalid.yml");
        Files.write(invalid.toPath(), "display: [unterminated\n  bad: : yaml".getBytes(StandardCharsets.UTF_8));
        assertTrue(ConfigManager.loadYamlUtf8(invalid, logger).getKeys(false).isEmpty());
    }

    @Test
    public void sanitizeLangCodeNormalizesAndBlocksTraversal() {
        assertEquals("zh_CN", ConfigManager.sanitizeLangCode(null));
        assertEquals("zh_CN", ConfigManager.sanitizeLangCode(""));
        assertEquals("zh_CN", ConfigManager.sanitizeLangCode("   "));
        assertEquals("zh_CN", ConfigManager.sanitizeLangCode("../config"));
        assertEquals("zh_CN", ConfigManager.sanitizeLangCode("dir/en_US"));
        assertEquals("zh_CN", ConfigManager.sanitizeLangCode("dir\\en_US"));
        assertEquals("en_US", ConfigManager.sanitizeLangCode("en-US"));
        assertEquals("en_US", ConfigManager.sanitizeLangCode("  en_US.yml  "));
        assertEquals("ja_JP", ConfigManager.sanitizeLangCode("ja-JP.YML"));
    }

    @Test
    public void loadMessagesSupportsBundledOverridesLegacyAndFallback() throws Exception {
        Logger logger = Logger.getLogger("ConfigManagerTest");
        File root = tempFolder.newFolder("plugin-data");
        File langDir = new File(root, "lang");
        assertTrue(langDir.mkdirs());

        // Legacy messages.yml should not override active en_US or bundled en_US fallback.
        Files.write(new File(root, "messages.yml").toPath(),
                ("reload-ok: '&aLegacy reload {count}'\nlegacy-only: '&bLegacy value'\n")
                        .getBytes(StandardCharsets.UTF_8));

        // Partial on-disk en_US.yml (also verifies case-insensitive lookup).
        Files.write(new File(langDir, "en_US.yml").toPath(),
                "no-permission: '&cCustom denied'\n".getBytes(StandardCharsets.UTF_8));

        ConfigManager.LanguageBundle en = ConfigManager.loadMessages(root, "en-us", logger);
        assertEquals("en_US", en.language);
        assertEquals("&cCustom denied", en.messages.getString("no-permission"));
        assertEquals("&aConfiguration reloaded. Loaded &e{count} &arecipes.", en.messages.getString("reload-ok"));
        assertEquals("&bLegacy value", en.messages.getString("legacy-only"));

        // Missing custom lang falls back to zh_CN.
        ConfigManager.LanguageBundle fallback = ConfigManager.loadMessages(root, "fr_FR", logger);
        assertEquals("zh_CN", fallback.language);
        assertEquals("&c你没有权限这么做。", fallback.messages.getString("no-permission"));

        // Custom lang file overrides zh_CN and inherits missing keys.
        Files.write(new File(langDir, "zh_TW.yml").toPath(),
                "prefix: '&8[&eShitForge&8] &r'\n".getBytes(StandardCharsets.UTF_8));
        ConfigManager.LanguageBundle custom = ConfigManager.loadMessages(root, "zh_TW", logger);
        assertEquals("zh_TW", custom.language);
        assertEquals("&8[&eShitForge&8] &r", custom.messages.getString("prefix"));
        assertEquals("&c你没有权限这么做。", custom.messages.getString("no-permission"));
    }

    @Test
    public void bundledZhCnAndEnUsHaveMatchingKeysAndMultiLineSections() {
        Logger logger = Logger.getLogger("ConfigManagerTest");
        YamlConfiguration zh = ConfigManager.loadYamlResource("lang/zh_CN.yml", logger);
        YamlConfiguration en = ConfigManager.loadYamlResource("lang/en_US.yml", logger);

        Set<String> zhKeys = leafKeys(zh);
        Set<String> enKeys = leafKeys(en);
        assertTrue(!zhKeys.isEmpty());
        assertEquals(zhKeys, enKeys);

        assertTrue(zh.isList("log.enabled") && zh.getStringList("log.enabled").size() > 1);
        assertTrue(en.isList("log.enabled") && en.getStringList("log.enabled").size() > 1);
        assertTrue(zh.isList("command-usage") && zh.getStringList("command-usage").size() > 1);
        assertTrue(en.isList("command-usage") && en.getStringList("command-usage").size() > 1);
    }

    @Test
    public void loadMessagesLogsLegacyWarningInActiveLanguage() throws Exception {
        File root = tempFolder.newFolder("plugin-data-en");
        Files.write(new File(root, "messages.yml").toPath(),
                "legacy-only: 'x'\n".getBytes(StandardCharsets.UTF_8));

        Logger logger = Logger.getLogger("ConfigManagerTest.enWarning");
        logger.setUseParentHandlers(false);
        List<String> logged = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record != null && record.getMessage() != null) logged.add(record.getMessage());
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        logger.addHandler(handler);
        try {
            ConfigManager.LanguageBundle bundle = ConfigManager.loadMessages(root, "en_US", logger);
            assertEquals("en_US", bundle.language);
            assertTrue(logged.contains(bundle.messages.getString("log.legacy-messages")));
        } finally {
            logger.removeHandler(handler);
        }
    }

    private static Set<String> leafKeys(YamlConfiguration yaml) {
        Set<String> keys = new HashSet<>();
        for (String key : yaml.getKeys(true)) {
            if (!yaml.isConfigurationSection(key)) keys.add(key);
        }
        return keys;
    }

    private static void assertItemRef(String expectedProvider, String expectedId, ItemRef actual) {
        assertEquals(expectedProvider, actual.getProvider());
        assertEquals(expectedId, actual.getId());
    }

    private static void writeWithUtf8Bom(File file, String content) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xEF);
        out.write(0xBB);
        out.write(0xBF);
        out.write(content.getBytes(StandardCharsets.UTF_8));
        Files.write(file.toPath(), out.toByteArray());
    }
}
