package com.shitbot.shitforge.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Recipe {
    private final String id;
    private final boolean enabled;
    private final int page;
    private final int priority;
    private final String permission;
    private final ItemRef output;
    private final int outputAmount;
    private final List<CurrencyCost> costs;
    private final double money;
    private final double points;
    private final List<RecipeMaterial> materials;
    private final Map<ItemRef, Integer> aggregatedMaterials;
    private final ItemRef displayItem;
    private final String displayName;
    private final List<String> displayAppendLore;
    private final String guiFile;
    private final String successSound;
    private final String failSound;

    public Recipe(String id, boolean enabled, int page, int priority, String permission,
                  ItemRef output, int outputAmount, List<CurrencyCost> costs,
                  List<RecipeMaterial> materials, ItemRef displayItem,
                  String displayName, List<String> displayAppendLore,
                  String guiFile, String successSound, String failSound) {
        this.id = id;
        this.enabled = enabled;
        this.page = Math.max(1, page);
        this.priority = priority;
        this.permission = permission == null ? "" : permission;
        this.output = output;
        this.outputAmount = Math.max(1, outputAmount);

        Map<String, CurrencyCost> mergedCosts = new LinkedHashMap<>();
        double vaultMoney = 0D;
        double playerPoints = 0D;
        if (costs != null) {
            for (CurrencyCost cost : costs) {
                if (cost == null || cost.getAmount() <= 0D) continue;
                String key = cost.key();
                CurrencyCost prev = mergedCosts.get(key);
                double total = prev == null ? cost.getAmount() : prev.getAmount() + cost.getAmount();
                mergedCosts.put(key, new CurrencyCost(cost.getProvider(), cost.getCurrencyId(), total));
                if ("vault".equals(cost.getProvider())) vaultMoney += cost.getAmount();
                else if ("playerpoints".equals(cost.getProvider())) playerPoints += cost.getAmount();
            }
        }
        this.costs = Collections.unmodifiableList(new ArrayList<>(mergedCosts.values()));
        this.money = vaultMoney;
        this.points = playerPoints;

        this.materials = materials == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(materials));

        Map<ItemRef, Integer> agg = new LinkedHashMap<>();
        for (RecipeMaterial mat : this.materials) {
            agg.merge(mat.getItem(), mat.getAmount(), Integer::sum);
        }
        this.aggregatedMaterials = Collections.unmodifiableMap(agg);

        this.displayItem = displayItem;
        this.displayName = displayName;
        this.displayAppendLore = displayAppendLore == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(displayAppendLore));
        this.guiFile = (guiFile == null || guiFile.trim().isEmpty()) ? id + ".yml" : guiFile;
        this.successSound = successSound == null ? "" : successSound.trim();
        this.failSound = failSound == null ? "" : failSound.trim();
    }

    public String getId() { return id; }
    public boolean isEnabled() { return enabled; }
    public int getPage() { return page; }
    public int getPriority() { return priority; }
    public String getPermission() { return permission; }
    public ItemRef getOutput() { return output; }
    public int getOutputAmount() { return outputAmount; }
    public List<CurrencyCost> getCosts() { return costs; }
    public double getMoney() { return money; }
    public double getPoints() { return points; }
    public List<RecipeMaterial> getMaterials() { return materials; }
    public Map<ItemRef, Integer> getAggregatedMaterials() { return aggregatedMaterials; }
    public ItemRef getDisplayItem() { return displayItem; }
    public String getDisplayName() { return displayName; }
    public List<String> getDisplayAppendLore() { return displayAppendLore; }
    public String getGuiFile() { return guiFile; }
    public String getSuccessSound() { return successSound; }
    public String getFailSound() { return failSound; }
}
