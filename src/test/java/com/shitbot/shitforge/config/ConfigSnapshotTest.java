package com.shitbot.shitforge.config;

import com.shitbot.shitforge.model.ItemRef;
import com.shitbot.shitforge.model.Recipe;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ConfigSnapshotTest {

    @Test
    public void getRecipeGuiMatchesExactNameAndYmlFallback() {
        YamlConfiguration swordGui = new YamlConfiguration();
        swordGui.set("rows", 4);
        Map<String, YamlConfiguration> guis = new HashMap<>();
        guis.put("sword.yml", swordGui);

        Recipe withExt = new Recipe("s1", true, 1, 0, "", new ItemRef("vanilla", "IRON_SWORD"),
                1, null, null, null, null, null, "sword.yml", "", "");
        Recipe withoutExt = new Recipe("s2", true, 1, 0, "", new ItemRef("vanilla", "IRON_SWORD"),
                1, null, null, null, null, null, "sword", "", "");
        Recipe missing = new Recipe("s3", true, 1, 0, "", new ItemRef("vanilla", "IRON_SWORD"),
                1, null, null, null, null, null, "missing", "", "");

        Map<String, Recipe> recipes = new LinkedHashMap<>();
        recipes.put("s1", withExt);
        recipes.put("s2", withoutExt);
        recipes.put("s3", missing);

        ConfigSnapshot snapshot = new ConfigSnapshot(
                new YamlConfiguration(),
                new YamlConfiguration(),
                new YamlConfiguration(),
                new YamlConfiguration(),
                guis,
                recipes,
                Collections.emptyMap()
        );

        assertSame(swordGui, snapshot.getRecipeGui(withExt));
        assertSame(swordGui, snapshot.getRecipeGui(withoutExt));
        assertEquals(0, snapshot.getRecipeGui(missing).getKeys(false).size());
        assertTrue(snapshot.shouldWarn("warn-once"));
        assertFalse(snapshot.shouldWarn("warn-once"));
        assertSame(snapshot.parseSlots("0-2", 9), snapshot.parseSlots("0-2", 9));
    }
}
