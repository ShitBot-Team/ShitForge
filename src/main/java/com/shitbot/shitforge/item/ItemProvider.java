package com.shitbot.shitforge.item;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * SPI for RPG and vanilla item sources.
 * Implementations must prefer direct plugin APIs and cache any unavoidable reflection.
 */
public interface ItemProvider {
    String key();

    String displayName();

    boolean isAvailable();

    ItemStack generate(Player player, String id, int amount);

    boolean matches(ItemStack stack, String id);

    default ItemMatcher prepareMatcher(String id) {
        return stack -> matches(stack, id);
    }

    default void refresh() {}
}
