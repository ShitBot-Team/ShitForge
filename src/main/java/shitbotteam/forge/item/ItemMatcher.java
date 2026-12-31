package shitbotteam.forge.item;

import org.bukkit.inventory.ItemStack;

@FunctionalInterface
public interface ItemMatcher {
    boolean matches(ItemStack stack);
}
