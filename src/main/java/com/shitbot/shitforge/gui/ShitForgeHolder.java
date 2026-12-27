package com.shitbot.shitforge.gui;

import org.bukkit.inventory.InventoryHolder;

import java.util.Map;

/**
 * Marker interface for all ShitForge inventories so listeners can identify them in O(1).
 */
public interface ShitForgeHolder extends InventoryHolder {
    Map<Integer, String> getActions();
}
