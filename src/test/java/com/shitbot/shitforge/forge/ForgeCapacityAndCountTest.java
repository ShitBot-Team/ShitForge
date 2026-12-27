package com.shitbot.shitforge.forge;

import com.shitbot.shitforge.item.ItemMatcher;
import com.shitbot.shitforge.item.ItemProvider;
import com.shitbot.shitforge.item.ItemService;
import com.shitbot.shitforge.item.VanillaItemProvider;
import com.shitbot.shitforge.model.ItemRef;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ForgeCapacityAndCountTest {

    @Test
    public void hasOutputCapacityRespectsRequireEmptySlot() {
        ItemStack iron = new ItemStack(Material.IRON_INGOT, 64);
        ItemStack[] full = new ItemStack[]{iron.clone(), iron.clone()};
        ItemStack[] oneEmpty = new ItemStack[]{iron.clone(), null};
        ItemStack oneOutput = new ItemStack(Material.IRON_SWORD, 1);

        assertFalse(ForgeService.hasOutputCapacity(full, Collections.singletonList(oneOutput), true));
        assertTrue(ForgeService.hasOutputCapacity(oneEmpty, Collections.singletonList(oneOutput), true));
        assertFalse(ForgeService.hasOutputCapacity(oneEmpty, Arrays.asList(oneOutput, oneOutput), true));
    }

    @Test
    public void hasOutputCapacityAllowsStackingWhenRequireEmptyIsFalse() {
        ItemStack[] fullWithRoom = new ItemStack[]{simpleStack(Material.IRON_INGOT, 60)};

        assertTrue(ForgeService.hasOutputCapacity(
                fullWithRoom,
                Collections.singletonList(simpleStack(Material.IRON_INGOT, 4)),
                false
        ));
        assertFalse(ForgeService.hasOutputCapacity(
                fullWithRoom,
                Collections.singletonList(simpleStack(Material.IRON_INGOT, 5)),
                false
        ));
    }

    private static ItemStack simpleStack(Material type, int amount) {
        return new ItemStack(type, amount) {
            @Override
            public boolean isSimilar(ItemStack stack) {
                return stack != null && stack.getType() == getType();
            }

            @Override
            public ItemStack clone() {
                return simpleStack(getType(), getAmount());
            }
        };
    }

    @Test
    public void countAllMatchesLegacyDataInSinglePass() throws Exception {
        // Avoid Bukkit.getPluginManager() by inserting VanillaItemProvider into an uninitialized-hook ItemService.
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field theUnsafe = unsafeClass.getDeclaredField("theUnsafe");
        theUnsafe.setAccessible(true);
        Object unsafe = theUnsafe.get(null);
        ItemService service = (ItemService) unsafeClass.getMethod("allocateInstance", Class.class)
                .invoke(unsafe, ItemService.class);

        Map<String, ItemProvider> map = new LinkedHashMap<>();
        VanillaItemProvider vanilla = new VanillaItemProvider();
        map.put(vanilla.key(), vanilla);
        Field providersField = ItemService.class.getDeclaredField("providers");
        providersField.setAccessible(true);
        providersField.set(service, map);

        ItemRef grayGlass = new ItemRef("vanilla", "GRAY_STAINED_GLASS_PANE");
        ItemRef blackGlass = new ItemRef("vanilla", "STAINED_GLASS_PANE:15");
        ItemRef iron = new ItemRef("vanilla", "IRON_INGOT");

        ItemStack grayStack = new ItemStack(Material.getMaterial("STAINED_GLASS_PANE"), 5, (short) 7);
        ItemStack blackStack = new ItemStack(Material.getMaterial("STAINED_GLASS_PANE"), 3, (short) 15);
        ItemStack[] inv = new ItemStack[]{
                grayStack,
                null,
                new ItemStack(Material.AIR),
                new ItemStack(Material.IRON_INGOT, 10),
                blackStack,
                grayStack.clone()
        };

        Map<ItemRef, Integer> counts = service.countAll(inv, Arrays.asList(grayGlass, blackGlass, iron));
        assertEquals(Integer.valueOf(10), counts.get(grayGlass));
        assertEquals(Integer.valueOf(3), counts.get(blackGlass));
        assertEquals(Integer.valueOf(10), counts.get(iron));
    }

    @Test
    public void consumeDisjointPrioritizesRpgMatcherOverVanilla() {
        ItemRef vanillaSword = new ItemRef("vanilla", "IRON_SWORD");
        ItemRef rpgSword = new ItemRef("mythicmobs", "Excalibur");

        ItemStack rpgItem = simpleStack(Material.IRON_SWORD, 1);
        ItemStack plainItem = simpleStack(Material.IRON_SWORD, 1);

        Map<ItemRef, Integer> required = new LinkedHashMap<>();
        // Deliberately list vanilla first to verify RPG matcher still gets priority.
        required.put(vanillaSword, 1);
        required.put(rpgSword, 1);

        Map<ItemRef, ItemMatcher> matchers = new LinkedHashMap<>();
        matchers.put(vanillaSword, stack -> stack.getType() == Material.IRON_SWORD);
        matchers.put(rpgSword, stack -> stack == rpgItem);

        // Case 1: Only the RPG sword is present -> must NOT double-count for both requirements.
        ItemStack[] onlyRpg = new ItemStack[]{rpgItem};
        Map<ItemRef, Integer> available1 = new LinkedHashMap<>();
        ItemRef missing1 = ForgeService.consumeDisjoint(onlyRpg, required, matchers, available1);
        assertEquals(vanillaSword, missing1);
        assertEquals(Integer.valueOf(1), available1.get(rpgSword));
        assertEquals(Integer.valueOf(0), available1.get(vanillaSword));

        // Case 2: Both present (RPG in slot 0, plain in slot 1) -> both satisfied cleanly.
        ItemStack[] both = new ItemStack[]{rpgItem, plainItem};
        Map<ItemRef, Integer> available2 = new LinkedHashMap<>();
        ItemRef missing2 = ForgeService.consumeDisjoint(both, required, matchers, available2);
        assertNull(missing2);
        assertNull(both[0]);
        assertNull(both[1]);

        // Case 3: RPG sword needs 2, only 1 present -> reports exact owned count for RPG item.
        Map<ItemRef, Integer> needTwoRpg = new LinkedHashMap<>();
        needTwoRpg.put(vanillaSword, 1);
        needTwoRpg.put(rpgSword, 2);
        ItemStack[] oneRpgOnePlain = new ItemStack[]{rpgItem, plainItem};
        Map<ItemRef, Integer> available3 = new LinkedHashMap<>();
        ItemRef missing3 = ForgeService.consumeDisjoint(oneRpgOnePlain, needTwoRpg, matchers, available3);
        assertEquals(rpgSword, missing3);
        assertEquals(Integer.valueOf(1), available3.get(rpgSword));
    }
}
