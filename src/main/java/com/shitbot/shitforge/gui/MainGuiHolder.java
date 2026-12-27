package com.shitbot.shitforge.gui;

import org.bukkit.inventory.Inventory;

import java.util.HashMap;
import java.util.Map;

public final class MainGuiHolder implements ShitForgeHolder {
    private final int page;
    private final boolean fixedPage;
    private Inventory inventory;
    private final Map<Integer, String> recipeSlots = new HashMap<>(32);
    private final Map<Integer, String> actions = new HashMap<>(16);

    public MainGuiHolder(int page, boolean fixedPage) {
        this.page = page;
        this.fixedPage = fixedPage;
    }

    public int getPage() { return page; }
    public boolean isFixedPage() { return fixedPage; }
    public void setInventory(Inventory inventory) { this.inventory = inventory; }

    @Override
    public Inventory getInventory() { return inventory; }

    public Map<Integer, String> getRecipeSlots() { return recipeSlots; }

    @Override
    public Map<Integer, String> getActions() { return actions; }
}
