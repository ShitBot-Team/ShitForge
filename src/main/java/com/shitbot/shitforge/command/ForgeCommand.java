package com.shitbot.shitforge.command;

import com.shitbot.shitforge.ShitForgePlugin;
import com.shitbot.shitforge.compat.InventoryCompat;
import com.shitbot.shitforge.compat.VersionUtil;
import com.shitbot.shitforge.config.ConfigValidator;
import com.shitbot.shitforge.economy.EconomyProvider;
import com.shitbot.shitforge.economy.EconomyService;
import com.shitbot.shitforge.gui.GuiService;
import com.shitbot.shitforge.item.ItemProvider;
import com.shitbot.shitforge.item.ItemService;
import com.shitbot.shitforge.model.ItemRef;
import com.shitbot.shitforge.model.Recipe;
import com.shitbot.shitforge.model.RecipeMaterial;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class ForgeCommand implements CommandExecutor, TabCompleter {
    private static final List<String> SUBCOMMANDS = Arrays.asList("open", "reload", "check", "debug", "providers");

    private final ShitForgePlugin plugin;
    private final GuiService gui;
    private final ItemService items;
    private final EconomyService economy;

    public ForgeCommand(ShitForgePlugin plugin, GuiService gui, ItemService items, EconomyService economy) {
        this.plugin = plugin;
        this.gui = gui;
        this.items = items;
        this.economy = economy;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || "open".equalsIgnoreCase(args[0])) {
            return handleOpen(sender, args);
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload":
                if (!sender.hasPermission("shitforge.admin")) {
                    plugin.sendMessage(sender, "no-permission", Collections.emptyMap());
                    return true;
                }
                plugin.reloadAll(sender);
                return true;
            case "check":
                if (!sender.hasPermission("shitforge.admin")) {
                    plugin.sendMessage(sender, "no-permission", Collections.emptyMap());
                    return true;
                }
                ConfigValidator.runCheck(plugin, sender);
                return true;
            case "debug":
                return handleDebug(sender);
            case "providers":
                return handleProviders(sender);
            default:
                sender.sendMessage("/" + label + " | open [配方ID] | reload | check | debug | providers");
                return true;
        }
    }

    private boolean handleOpen(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            plugin.sendMessage(sender, "player-only", Collections.emptyMap());
            return true;
        }
        Player player = (Player) sender;
        if (!player.hasPermission("shitforge.use")) {
            plugin.sendMessage(player, "no-permission", Collections.emptyMap());
            return true;
        }
        if (args.length >= 2) {
            Recipe recipe = plugin.getSnapshot().getRecipe(args[1]);
            gui.openRecipe(player, args[1], recipe == null ? 1 : recipe.getPage());
        } else {
            gui.openMain(player, 1);
        }
        return true;
    }

    private boolean handleDebug(CommandSender sender) {
        if (!(sender instanceof Player)) {
            plugin.sendMessage(sender, "player-only", Collections.emptyMap());
            return true;
        }
        if (!sender.hasPermission("shitforge.admin")) {
            plugin.sendMessage(sender, "no-permission", Collections.emptyMap());
            return true;
        }
        Player player = (Player) sender;
        ItemStack hand = InventoryCompat.getMainHand(player.getInventory());
        Map<String, String> ph = new LinkedHashMap<>(2);
        ph.put("item", identifyKnown(hand));
        plugin.sendMessage(player, "debug-hand", ph);
        return true;
    }

    private boolean handleProviders(CommandSender sender) {
        if (!sender.hasPermission("shitforge.admin")) {
            plugin.sendMessage(sender, "no-permission", Collections.emptyMap());
            return true;
        }
        sender.sendMessage("§8[§6ShitForge§8] §7MC=§f" + VersionUtil.versionString()
                + " §7Folia=§f" + VersionUtil.isFolia()
                + " §7PAPI=§f" + plugin.getPlaceholderHook().isAvailable());

        StringBuilder itemList = new StringBuilder("§8[§6ShitForge§8] §7物品适配: ");
        boolean first = true;
        for (ItemProvider provider : items.providers().values()) {
            if (!first) itemList.append("§7, ");
            itemList.append(provider.isAvailable() ? "§a" : "§8").append(provider.displayName());
            first = false;
        }
        sender.sendMessage(itemList.toString());

        StringBuilder ecoList = new StringBuilder("§8[§6ShitForge§8] §7经济适配: ");
        first = true;
        for (EconomyProvider provider : economy.providers().values()) {
            if (!first) ecoList.append("§7, ");
            ecoList.append(provider.isAvailable() ? "§a" : "§8").append(provider.displayName());
            first = false;
        }
        sender.sendMessage(ecoList.toString());
        return true;
    }

    private String identifyKnown(ItemStack stack) {
        if (InventoryCompat.isAir(stack)) return "AIR";
        Set<ItemRef> refs = new LinkedHashSet<>();
        for (Recipe recipe : plugin.getSnapshot().getRecipesById().values()) {
            refs.add(recipe.getOutput());
            if (recipe.getDisplayItem() != null) refs.add(recipe.getDisplayItem());
            for (RecipeMaterial material : recipe.getMaterials()) refs.add(material.getItem());
        }
        for (ItemRef ref : refs) {
            if (items.matches(stack, ref)) return ref.toString();
        }
        return "未匹配到当前已加载配方中的物品";
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> allowed = sender.hasPermission("shitforge.admin")
                    ? SUBCOMMANDS
                    : Collections.singletonList("open");
            return filter(allowed, args[0]);
        }
        if (args.length == 2 && "open".equalsIgnoreCase(args[0])) {
            List<String> visible = new ArrayList<>();
            for (Recipe recipe : plugin.getSnapshot().getSortedRecipes()) {
                if (recipe.getPermission().isEmpty() || sender.hasPermission(recipe.getPermission())) {
                    visible.add(recipe.getId());
                }
            }
            return filter(visible, args[1]);
        }
        return Collections.emptyList();
    }

    private static List<String> filter(List<String> input, String prefix) {
        String low = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String value : input) {
            if (value.toLowerCase(Locale.ROOT).startsWith(low)) out.add(value);
        }
        return out;
    }
}
