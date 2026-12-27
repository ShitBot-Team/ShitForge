package com.shitbot.shitforge.config;

import com.shitbot.shitforge.model.ItemRef;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
