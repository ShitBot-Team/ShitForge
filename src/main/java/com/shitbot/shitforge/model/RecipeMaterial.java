package com.shitbot.shitforge.model;

public final class RecipeMaterial {
    private final ItemRef item;
    private final int amount;
    private final String displayName;

    public RecipeMaterial(ItemRef item, int amount, String displayName) {
        this.item = item;
        this.amount = Math.max(1, amount);
        this.displayName = displayName;
    }

    public ItemRef getItem() { return item; }
    public int getAmount() { return amount; }
    public String getDisplayName() { return displayName; }
}
