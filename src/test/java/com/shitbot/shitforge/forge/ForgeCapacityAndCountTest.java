package com.shitbot.shitforge.forge;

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
}
