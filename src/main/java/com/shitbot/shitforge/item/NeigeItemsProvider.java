package com.shitbot.shitforge.item;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import pers.neige.neigeitems.manager.ItemManager;

/**
 * Direct NeigeItems API provider.
 */
public final class NeigeItemsProvider implements ItemProvider {
    @Override
    public String key() { return "neigeitems"; }

    @Override
    public String displayName() { return "NeigeItems"; }

    @Override
    public boolean isAvailable() {
        return Bukkit.getPluginManager().isPluginEnabled("NeigeItems");
    }

    @Override
    public ItemStack generate(Player player, String id, int amount) {
        if (!isAvailable() || id == null || id.isEmpty()) return null;
        try {
            ItemStack stack = ItemManager.INSTANCE.getItemStack(id, player);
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
        return stack -> {
            if (stack == null) return false;
            try {
                String actual = ItemManager.INSTANCE.getItemId(stack);
                return id.equals(actual);
            } catch (Throwable ignored) {
                return false;
            }
        };
    }
}
