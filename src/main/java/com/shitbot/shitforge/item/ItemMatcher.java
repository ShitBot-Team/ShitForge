package com.shitbot.shitforge.item;

import org.bukkit.inventory.ItemStack;

@FunctionalInterface
public interface ItemMatcher {
    boolean matches(ItemStack stack);
}
