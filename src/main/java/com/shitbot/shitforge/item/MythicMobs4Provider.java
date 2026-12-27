package com.shitbot.shitforge.item;

import io.lumine.xikage.mythicmobs.MythicMobs;
import io.lumine.xikage.mythicmobs.util.jnbt.CompoundTag;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Direct MythicMobs 4.x API provider.
 * Uses MYTHIC_TYPE NBT tag when present; prepares expected item once per matcher.
 */
public final class MythicMobs4Provider implements ItemProvider {
    @Override
    public String key() { return "mythicmobs"; }

    @Override
    public String displayName() { return "MythicMobs(v4)"; }

    @Override
    public boolean isAvailable() {
        return Bukkit.getPluginManager().isPluginEnabled("MythicMobs");
    }

    @Override
    public ItemStack generate(Player player, String id, int amount) {
        if (!isAvailable() || id == null || id.isEmpty()) return null;
        try {
            ItemStack stack = MythicMobs.inst().getItemManager().getItemStack(id);
            if (stack == null) return null;
            stack = stack.clone();
            stack.setAmount(Math.max(1, amount));
            return stack;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override
    public boolean matches(ItemStack stack, String id) {
        return prepareMatcher(id).matches(stack);
    }

    @Override
    public ItemMatcher prepareMatcher(String id) {
        if (!isAvailable() || id == null || id.isEmpty()) return stack -> false;
        try {
            ItemStack expectedStack = MythicMobs.inst().getItemManager().getItemStack(id);
            if (expectedStack == null) return stack -> false;

            CompoundTag expected = MythicMobs.inst().getVolatileCodeHandler().getItemHandler().getNBTData(expectedStack);
            final ItemStack expectedOne = expectedStack.clone();
            expectedOne.setAmount(1);
            if (expected != null && expected.containsKey("MYTHIC_TYPE")) {
                final String expectedType = expected.getString("MYTHIC_TYPE");
                return stack -> {
                    if (stack == null) return false;
                    try {
                        CompoundTag actual = MythicMobs.inst().getVolatileCodeHandler().getItemHandler().getNBTData(stack);
                        if (actual != null && actual.containsKey("MYTHIC_TYPE")) {
                            return expectedType.equals(actual.getString("MYTHIC_TYPE"));
                        }
                        ItemStack actualOne = stack.clone();
                        actualOne.setAmount(1);
                        return actualOne.isSimilar(expectedOne);
                    } catch (Throwable ignored) {
                        return false;
                    }
                };
            }
            return stack -> {
                if (stack == null) return false;
                try {
                    ItemStack actualOne = stack.clone();
                    actualOne.setAmount(1);
                    return actualOne.isSimilar(expectedOne);
                } catch (Throwable ignored) {
                    return false;
                }
            };
        } catch (Throwable ignored) {
            return stack -> false;
        }
    }
}
