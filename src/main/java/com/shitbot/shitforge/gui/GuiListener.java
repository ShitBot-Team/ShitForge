package com.shitbot.shitforge.gui;

import com.shitbot.shitforge.ShitForgePlugin;
import com.shitbot.shitforge.compat.InventoryCompat;
import com.shitbot.shitforge.forge.ForgeResult;
import com.shitbot.shitforge.forge.ForgeService;
import com.shitbot.shitforge.model.Recipe;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.Locale;

/**
 * Handles ShitForge GUI clicks/drags without referencing InventoryView
 * so it works seamlessly from MC 1.7.10 through 26.3.
 */
public final class GuiListener implements Listener {
    private final ShitForgePlugin plugin;
    private final GuiService gui;
    private final ForgeService forge;

    public GuiListener(ShitForgePlugin plugin, GuiService gui, ForgeService forge) {
        this.plugin = plugin;
        this.gui = gui;
        this.forge = forge;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        Inventory top = InventoryCompat.topInventory(event);
        if (top == null) return;
        InventoryHolder rawHolder = top.getHolder();
        if (!(rawHolder instanceof ShitForgeHolder)) return;

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();

        int rawSlot = event.getRawSlot();
        if (rawSlot < 0 || rawSlot >= top.getSize()) return;

        // Bukkit forbids opening/closing inventories (and discourages inventory mutation) from inside
        // InventoryClickEvent; defer the action to the next tick on the player's owning thread.
        final ShitForgeHolder holder = (ShitForgeHolder) rawHolder;
        final int slot = rawSlot;
        plugin.getScheduler().runEntityNextTick(player, () -> dispatch(player, holder, slot));
    }

    private void dispatch(Player player, ShitForgeHolder holder, int rawSlot) {
        if (!player.isOnline()) return;
        // Ignore clicks queued for a GUI that is no longer open (closed, or replaced by an earlier
        // queued click); this also stops rapid double-clicks from forging twice unintentionally.
        Inventory current = InventoryCompat.openTopInventory(player);
        if (current != null && current.getHolder() != holder) return;

        if (holder instanceof MainGuiHolder) {
            MainGuiHolder main = (MainGuiHolder) holder;
            String recipeId = main.getRecipeSlots().get(rawSlot);
            if (recipeId != null) {
                gui.openRecipe(player, recipeId, main.getPage(), main.isFixedPage());
                return;
            }
            handleMainAction(player, main, rawSlot);
            return;
        }

        if (holder instanceof RecipeGuiHolder) {
            handleRecipeAction(player, (RecipeGuiHolder) holder, rawSlot);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        Inventory top = InventoryCompat.topInventory(event);
        if (top != null && top.getHolder() instanceof ShitForgeHolder) {
            event.setCancelled(true);
        }
    }

    private void handleMainAction(Player player, MainGuiHolder holder, int rawSlot) {
        String action = holder.getActions().get(rawSlot);
        if (action == null) return;
        switch (action.toLowerCase(Locale.ROOT)) {
            case "previous":
                gui.openMain(player, holder.getPage() - 1);
                break;
            case "next":
                gui.openMain(player, holder.getPage() + 1);
                break;
            case "close":
                player.closeInventory();
                break;
            default:
                break;
        }
    }

    private void handleRecipeAction(Player player, RecipeGuiHolder holder, int rawSlot) {
        String action = holder.getActions().get(rawSlot);
        if (action == null) return;
        switch (action.toLowerCase(Locale.ROOT)) {
            case "forge":
                Recipe recipe = plugin.getSnapshot().getRecipe(holder.getRecipeId());
                ForgeResult result = forge.forge(player, recipe);
                plugin.sendMessage(player, result.getMessageKey(), result.getPlaceholders());
                if (result.isSuccess()) {
                    gui.openRecipe(player, holder.getRecipeId(), holder.getReturnPage(), holder.isReturnFixedPage());
                }
                break;
            case "back":
                if (holder.isReturnFixedPage()) gui.openMainFixed(player, holder.getReturnPage());
                else gui.openMain(player, holder.getReturnPage());
                break;
            case "close":
                player.closeInventory();
                break;
            default:
                break;
        }
    }
}
