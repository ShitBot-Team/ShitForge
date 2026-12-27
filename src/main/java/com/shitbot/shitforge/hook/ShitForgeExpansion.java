package com.shitbot.shitforge.hook;

import com.shitbot.shitforge.ShitForgePlugin;
import com.shitbot.shitforge.config.ConfigSnapshot;
import com.shitbot.shitforge.model.Recipe;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/**
 * PlaceholderAPI expansion exposing:
 * - %shitforge_recipe_count%
 * - %shitforge_max_page%
 * - %shitforge_recipe_exists_<id>%
 */
final class ShitForgeExpansion extends PlaceholderExpansion {
    private final ShitForgePlugin plugin;

    ShitForgeExpansion(ShitForgePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() { return "shitforge"; }

    @Override
    public String getAuthor() { return "ShitBot-Team"; }

    @Override
    public String getVersion() { return plugin.getDescription().getVersion(); }

    @Override
    public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        ConfigSnapshot snapshot = plugin.getSnapshot();
        if (snapshot == null || params == null) return "";
        if ("recipe_count".equalsIgnoreCase(params)) {
            return String.valueOf(snapshot.getSortedRecipes().size());
        }
        if ("max_page".equalsIgnoreCase(params)) {
            return String.valueOf(snapshot.getMaxPage());
        }
        if (params.startsWith("recipe_exists_")) {
            Recipe recipe = snapshot.getRecipe(params.substring("recipe_exists_".length()));
            return String.valueOf(recipe != null && recipe.isEnabled());
        }
        return null;
    }
}
