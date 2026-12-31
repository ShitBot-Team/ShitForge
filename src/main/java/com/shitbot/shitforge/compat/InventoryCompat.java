package com.shitbot.shitforge.compat;

import org.bukkit.Material;
import org.bukkit.entity.HumanEntity;
import org.bukkit.event.inventory.InventoryEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.lang.reflect.Method;

/**
 * Compatibility layer for Inventory / PlayerInventory across MC 1.7.10 - 26.3.
 * Specifically avoids linking against InventoryView (changed from class to interface in 1.21).
 */
public final class InventoryCompat {
    private static final int LEGACY_TITLE_LIMIT = 32;
    private static final Method GET_STORAGE_CONTENTS =
            ReflectUtil.findMethod(Inventory.class, "getStorageContents");
    private static final Method SET_STORAGE_CONTENTS =
            ReflectUtil.findMethod(Inventory.class, "setStorageContents", ItemStack[].class);
    private static final Method GET_MAIN_HAND =
            ReflectUtil.findMethod(PlayerInventory.class, "getItemInMainHand");
    // InventoryView is a class before 1.21 and an interface afterwards; only ever call it reflectively.
    private static final Method GET_OPEN_INVENTORY =
            ReflectUtil.findMethod(HumanEntity.class, "getOpenInventory");
    private static final Class<?> INVENTORY_VIEW_CLASS =
            ReflectUtil.findClass("org.bukkit.inventory.InventoryView");
    private static final Method VIEW_GET_TOP_INVENTORY =
            ReflectUtil.findMethod(INVENTORY_VIEW_CLASS, "getTopInventory");

    private InventoryCompat() {}

    /**
     * Always reads the top inventory via InventoryEvent#getInventory() to avoid
     * InventoryView bytecode incompatibility between 1.20.6 (class) and 1.21+ (interface).
     */
    public static Inventory topInventory(InventoryEvent event) {
        return event.getInventory();
    }

    /**
     * Returns the top inventory of the entity's currently open view, or {@code null} when it
     * cannot be determined. Uses reflection so no InventoryView call site is linked into bytecode.
     */
    public static Inventory openTopInventory(HumanEntity entity) {
        if (entity == null || GET_OPEN_INVENTORY == null || VIEW_GET_TOP_INVENTORY == null) return null;
        Object view = ReflectUtil.invoke(GET_OPEN_INVENTORY, entity);
        if (view == null) return null;
        Object top = ReflectUtil.invoke(VIEW_GET_TOP_INVENTORY, view);
        return top instanceof Inventory ? (Inventory) top : null;
    }

    public static ItemStack[] getStorageContents(PlayerInventory inventory) {
        if (GET_STORAGE_CONTENTS != null) {
            Object result = ReflectUtil.invoke(GET_STORAGE_CONTENTS, inventory);
            if (result instanceof ItemStack[]) return (ItemStack[]) result;
        }
        // On 1.7.10 - 1.8.8, getContents() returns the 36 main storage slots (excluding armor).
        return inventory.getContents();
    }

    /**
     * Writes the main storage slots. Failures are propagated (never swallowed) so that a forge
     * transaction can roll back instead of granting output without consuming materials.
     */
    public static void setStorageContents(PlayerInventory inventory, ItemStack[] contents) {
        if (SET_STORAGE_CONTENTS != null) {
            ReflectUtil.invokeOrThrow(SET_STORAGE_CONTENTS, inventory, (Object) contents);
            return;
        }
        inventory.setContents(contents);
    }

    @SuppressWarnings("deprecation")
    public static ItemStack getMainHand(PlayerInventory inventory) {
        if (GET_MAIN_HAND != null) {
            Object result = ReflectUtil.invoke(GET_MAIN_HAND, inventory);
            return result instanceof ItemStack ? (ItemStack) result : null;
        }
        return inventory.getItemInHand();
    }

    public static boolean isAir(ItemStack stack) {
        if (stack == null || stack.getAmount() <= 0) return true;
        Material type = stack.getType();
        if (type == null || type == Material.AIR) return true;
        String name = type.name();
        return name.equals("CAVE_AIR") || name.equals("VOID_AIR");
    }

    public static String clipTitle(String coloredTitle) {
        if (coloredTitle == null) return "";
        if (!VersionUtil.hasLegacyTitleLimit() || coloredTitle.length() <= LEGACY_TITLE_LIMIT) {
            return coloredTitle;
        }
        String clipped = coloredTitle.substring(0, LEGACY_TITLE_LIMIT);
        return clipped.charAt(clipped.length() - 1) == '\u00a7'
                ? clipped.substring(0, clipped.length() - 1)
                : clipped;
    }
}
