package com.shitbot.shitforge.config;

import com.shitbot.shitforge.model.CurrencyCost;
import com.shitbot.shitforge.model.ItemRef;
import com.shitbot.shitforge.model.Recipe;
import com.shitbot.shitforge.model.RecipeMaterial;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ConfigValidatorTest {

    @Test
    public void validateStaticReportsOverflowMissingGuiAndOverlaps() {
        YamlConfiguration mainGui = new YamlConfiguration();
        mainGui.set("rows", 6);
        mainGui.set("recipe-slots", "10");
        mainGui.set("previous-page.slot", 10);
        mainGui.set("custom-items.deco.slots", "10");

        YamlConfiguration forgeDefault = new YamlConfiguration();
        forgeDefault.set("rows", 3);
        forgeDefault.set("output.slot", 99);
        forgeDefault.set("materials.slots", "10");
        forgeDefault.set("forge-button.slot", 10);
        forgeDefault.set("back-button.slot", 10);

        Recipe r1 = new Recipe(
                "r1", true, 1, 1, "",
                new ItemRef("vanilla", "IRON_SWORD"), 1,
                Collections.singletonList(new CurrencyCost("vault", "", 10)),
                Arrays.asList(
                        new RecipeMaterial(new ItemRef("vanilla", "IRON_INGOT"), 2, null),
                        new RecipeMaterial(new ItemRef("vanilla", "STICK"), 1, null)
                ),
                null, null, null, "missing_gui.yml", "", ""
        );
        Recipe r2 = new Recipe(
                "r2", true, 1, 2, "",
                new ItemRef("vanilla", "GOLD_INGOT"), 1,
                null, null, null, null, null, "r2", "", ""
        );
        Recipe disabled = new Recipe(
                "off", false, 1, 3, "",
                new ItemRef("vanilla", "COAL"), 1,
                null, null, null, null, null, "off.yml", "", ""
        );

        Map<String, YamlConfiguration> recipeGuis = new HashMap<>();
        recipeGuis.put("r2.yml", new YamlConfiguration());

        Map<String, Recipe> recipes = new LinkedHashMap<>();
        recipes.put("r1", r1);
        recipes.put("r2", r2);
        recipes.put("off", disabled);

        ConfigSnapshot snapshot = new ConfigSnapshot(
                new YamlConfiguration(),
                new YamlConfiguration(),
                mainGui,
                forgeDefault,
                recipeGuis,
                recipes,
                Collections.emptyMap()
        );

        ConfigValidator.Report report = ConfigValidator.validateStatic(snapshot);
        assertEquals(2, report.getEnabledRecipes());
        assertEquals(1, report.getDisabledRecipes());
        assertEquals(1, report.getMaxPage());
        assertEquals(2, report.errorCount()); // output.slot out of bounds for both enabled recipes
        assertTrue(report.warnCount() >= 6);
        assertTrue(report.getRefsToProbe().contains(new ItemRef("vanilla", "IRON_SWORD")));
        assertTrue(report.getRefsToProbe().contains(new ItemRef("vanilla", "IRON_INGOT")));
        assertTrue(report.getEconomyProviders().contains("vault"));
        // Disabled recipe should not be probed.
        assertEquals(false, report.getRefsToProbe().contains(new ItemRef("vanilla", "COAL")));
    }

    @Test
    public void validateStaticPassesCleanConfiguration() {
        YamlConfiguration mainGui = new YamlConfiguration();
        mainGui.set("rows", 6);
        mainGui.set("recipe-slots", "10-16");
        mainGui.set("previous-page.slot", 45);
        mainGui.set("next-page.slot", 53);

        YamlConfiguration forgeDefault = new YamlConfiguration();
        forgeDefault.set("rows", 4);
        forgeDefault.set("output.slot", 4);
        forgeDefault.set("materials.slots", "11-15");
        forgeDefault.set("forge-button.slot", 22);
        forgeDefault.set("back-button.slot", 27);

        Recipe r1 = new Recipe(
                "clean", true, 1, 1, "",
                new ItemRef("vanilla", "IRON_SWORD"), 1,
                null,
                Collections.singletonList(new RecipeMaterial(new ItemRef("vanilla", "IRON_INGOT"), 2, null)),
                null, null, null, "clean", "", ""
        );
        Map<String, YamlConfiguration> recipeGuis = Collections.singletonMap("clean.yml", new YamlConfiguration());

        ConfigSnapshot snapshot = new ConfigSnapshot(
                new YamlConfiguration(),
                new YamlConfiguration(),
                mainGui,
                forgeDefault,
                recipeGuis,
                Collections.singletonMap("clean", r1),
                Collections.emptyMap()
        );

        ConfigValidator.Report report = ConfigValidator.validateStatic(snapshot);
        assertEquals(0, report.errorCount());
        assertEquals(0, report.warnCount());
    }
}
