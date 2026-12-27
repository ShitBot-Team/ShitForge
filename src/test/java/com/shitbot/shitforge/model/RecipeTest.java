package com.shitbot.shitforge.model;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RecipeTest {

    @Test
    public void aggregatesDuplicateMaterialItemRefsInOrder() {
        ItemRef gemLower = new ItemRef("mm", "fire_gem");
        ItemRef gemUpper = new ItemRef("MM", "fire_gem");
        ItemRef ingot = new ItemRef("vanilla", "IRON_INGOT");

        List<RecipeMaterial> materials = Arrays.asList(
                new RecipeMaterial(gemLower, 2, "Fire Gem"),
                new RecipeMaterial(ingot, 5, "Iron"),
                new RecipeMaterial(gemUpper, 3, "Fire Gem Again")
        );

        Recipe recipe = new Recipe(
                "blade", true, 1, 10, "",
                new ItemRef("mm", "blade"), 1,
                null, materials, null, "Blade", null, "blade.yml", "", ""
        );

        Map<ItemRef, Integer> agg = recipe.getAggregatedMaterials();
        assertEquals(2, agg.size());
        assertEquals(Integer.valueOf(5), agg.get(new ItemRef("mm", "fire_gem")));
        assertEquals(Integer.valueOf(5), agg.get(ingot));

        List<ItemRef> keys = new ArrayList<>(agg.keySet());
        assertEquals(gemLower, keys.get(0));
        assertEquals(ingot, keys.get(1));
    }

    @Test
    public void aggregatesCurrenciesAndFiltersNonPositiveOrNullCosts() {
        List<CurrencyCost> costs = Arrays.asList(
                new CurrencyCost("vault", "", 100.5),
                new CurrencyCost("VAULT", "", 49.5),
                new CurrencyCost("playerpoints", "", 20),
                new CurrencyCost("PlayerPoints", "", 30),
                new CurrencyCost("coinsengine", "gems", 15),
                new CurrencyCost("coinsengine", "gems", 5),
                new CurrencyCost("vault", "", 0),
                new CurrencyCost("playerpoints", "", -25),
                null
        );

        Recipe recipe = new Recipe(
                "ring", true, 1, 0, null,
                new ItemRef("vanilla", "GOLD_INGOT"), 1,
                costs, null, null, null, null, "   ", null, null
        );

        assertEquals(150.0, recipe.getMoney(), 0.0001);
        assertEquals(50.0, recipe.getPoints(), 0.0001);
        assertEquals(3, recipe.getCosts().size());
        assertEquals("vault", recipe.getCosts().get(0).key());
        assertEquals(150.0, recipe.getCosts().get(0).getAmount(), 0.0001);
        assertEquals("playerpoints", recipe.getCosts().get(1).key());
        assertEquals(50.0, recipe.getCosts().get(1).getAmount(), 0.0001);
        assertEquals("coinsengine:gems", recipe.getCosts().get(2).key());
        assertEquals(20.0, recipe.getCosts().get(2).getAmount(), 0.0001);
        assertEquals("", recipe.getPermission());
        assertEquals("ring.yml", recipe.getGuiFile());
        assertEquals("", recipe.getSuccessSound());
        assertEquals("", recipe.getFailSound());
    }

    @Test
    public void clampsPageOutputAmountAndMaterialAmount() {
        RecipeMaterial zeroMat = new RecipeMaterial(new ItemRef("vanilla", "COAL"), 0, null);
        RecipeMaterial negativeMat = new RecipeMaterial(new ItemRef("vanilla", "COAL"), -4, null);
        CurrencyCost negativeCost = new CurrencyCost("vault", "", -100.0);

        assertEquals(1, zeroMat.getAmount());
        assertEquals(1, negativeMat.getAmount());
        assertEquals(0.0, negativeCost.getAmount(), 0.0001);

        Recipe recipe = new Recipe(
                "clamped", true, 0, 5, "perm.use",
                new ItemRef("vanilla", "DIAMOND"), -3,
                Arrays.asList(negativeCost),
                Arrays.asList(zeroMat, negativeMat),
                null, null, null, "gui.yml", "  ok  ", "  fail  "
        );

        assertEquals(1, recipe.getPage());
        assertEquals(1, recipe.getOutputAmount());
        assertEquals(Integer.valueOf(2), recipe.getAggregatedMaterials().get(new ItemRef("vanilla", "COAL")));
        assertTrue(recipe.getCosts().isEmpty());
        assertEquals(0.0, recipe.getMoney(), 0.0001);
        assertEquals("ok", recipe.getSuccessSound());
        assertEquals("fail", recipe.getFailSound());

        Recipe negativePage = new Recipe(
                "neg_page", false, -10, 0, "",
                new ItemRef("vanilla", "STICK"), 0,
                null, null, null, null, null, null, "", ""
        );
        assertEquals(1, negativePage.getPage());
        assertEquals(1, negativePage.getOutputAmount());
        assertEquals("neg_page.yml", negativePage.getGuiFile());
    }

    @Test
    public void exposedCollectionsAreImmutableAndDefensivelyCopied() {
        List<CurrencyCost> costs = new ArrayList<>();
        costs.add(new CurrencyCost("vault", "", 10));
        List<RecipeMaterial> materials = new ArrayList<>();
        materials.add(new RecipeMaterial(new ItemRef("vanilla", "STICK"), 2, "Stick"));
        List<String> lore = new ArrayList<>();
        lore.add("Line 1");

        Recipe recipe = new Recipe(
                "immutable", true, 1, 0, "",
                new ItemRef("vanilla", "STICK"), 1,
                costs, materials, null, "Stick", lore, "immutable.yml", "", ""
        );

        // Mutating original lists must not affect the recipe.
        costs.add(new CurrencyCost("vault", "", 999));
        materials.add(new RecipeMaterial(new ItemRef("vanilla", "DIAMOND"), 9, "Diamond"));
        lore.add("Line 2");

        assertEquals(1, recipe.getCosts().size());
        assertEquals(1, recipe.getMaterials().size());
        assertEquals(1, recipe.getAggregatedMaterials().size());
        assertEquals(1, recipe.getDisplayAppendLore().size());

        assertUnmodifiable(() -> recipe.getCosts().add(new CurrencyCost("vault", "", 1)));
        assertUnmodifiable(() -> recipe.getMaterials().add(
                new RecipeMaterial(new ItemRef("vanilla", "COAL"), 1, "Coal")));
        assertUnmodifiable(() -> recipe.getAggregatedMaterials().put(new ItemRef("vanilla", "COAL"), 1));
        assertUnmodifiable(() -> recipe.getDisplayAppendLore().add("Extra"));
    }

    private static void assertUnmodifiable(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Expected UnsupportedOperationException");
        } catch (UnsupportedOperationException expected) {
            // expected
        }
    }
}
