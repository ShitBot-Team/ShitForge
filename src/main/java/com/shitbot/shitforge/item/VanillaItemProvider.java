package com.shitbot.shitforge.item;

import com.shitbot.shitforge.compat.MaterialCompat;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Cross-version vanilla item provider (MC 1.7.10 - 26.3).
 * Supports both legacy "STAINED_GLASS_PANE:7" and flattened "GRAY_STAINED_GLASS_PANE".
 */
public final class VanillaItemProvider implements ItemProvider {
    @Override
    public String key() { return "vanilla"; }

    @Override
    public String displayName() { return "Minecraft"; }

    @Override
    public boolean isAvailable() { return true; }

    @Override
    public ItemStack generate(Player player, String id, int amount) {
        MaterialCompat.ResolvedMaterial resolved = MaterialCompat.resolve(id);
        return resolved.isValid() ? MaterialCompat.createStack(resolved, amount) : null;
    }

    @Override
    public boolean matches(ItemStack stack, String id) {
        return prepareMatcher(id).matches(stack);
    }

    @Override
    public ItemMatcher prepareMatcher(String id) {
        final MaterialCompat.ResolvedMaterial resolved = MaterialCompat.resolve(id);
        if (!resolved.isValid()) return stack -> false;
        return stack -> MaterialCompat.matches(stack, resolved);
    }
}
