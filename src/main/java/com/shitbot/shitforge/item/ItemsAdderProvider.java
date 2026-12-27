package com.shitbot.shitforge.item;

import dev.lone.itemsadder.api.CustomStack;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Direct ItemsAdder API provider.
 */
public final class ItemsAdderProvider implements ItemProvider {
    @Override
    public String key() { return "itemsadder"; }

    @Override
    public String displayName() { return "ItemsAdder"; }

    @Override
    public boolean isAvailable() {
        return Bukkit.getPluginManager().isPluginEnabled("ItemsAdder");
    }

    @Override
    public ItemStack generate(Player player, String id, int amount) {
        if (!isAvailable() || id == null || id.isEmpty()) return null;
        try {
            CustomStack custom = CustomStack.getInstance(id);
            if (custom == null) return null;
            ItemStack stack = custom.getItemStack();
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
        final boolean hasNamespace = id.indexOf(':') >= 0;
        return stack -> {
            if (stack == null) return false;
            try {
                CustomStack custom = CustomStack.byItemStack(stack);
                if (custom == null) return false;
                String actual = hasNamespace ? custom.getNamespacedID() : custom.getId();
                return id.equals(actual);
            } catch (Throwable ignored) {
                return false;
            }
        };
    }
}
