package com.shitbot.shitforge.gui;

import org.bukkit.inventory.Inventory;

import java.util.HashMap;
import java.util.Map;

public final class RecipeGuiHolder implements ShitForgeHolder {
    private final String recipeId;
    private final int returnPage;
    private final boolean returnFixedPage;
    private Inventory inventory;
    private final Map<Integer, String> actions = new HashMap<>(16);

    public RecipeGuiHolder(String recipeId, int returnPage, boolean returnFixedPage) {
        this.recipeId = recipeId;
        this.returnPage = returnPage;
        this.returnFixedPage = returnFixedPage;
    }

    public String getRecipeId() { return recipeId; }
    public int getReturnPage() { return returnPage; }
    public boolean isReturnFixedPage() { return returnFixedPage; }
    public void setInventory(Inventory inventory) { this.inventory = inventory; }

    @Override
    public Inventory getInventory() { return inventory; }

    @Override
    public Map<Integer, String> getActions() { return actions; }
}
