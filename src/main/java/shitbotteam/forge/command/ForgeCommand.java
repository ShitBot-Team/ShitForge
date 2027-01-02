package shitbotteam.forge.command;

import shitbotteam.forge.ShitForgePlugin;
import shitbotteam.forge.compat.InventoryCompat;
import shitbotteam.forge.compat.VersionUtil;
import shitbotteam.forge.config.ConfigSnapshot;
import shitbotteam.forge.config.ConfigValidator;
import shitbotteam.forge.economy.EconomyProvider;
import shitbotteam.forge.economy.EconomyService;
import shitbotteam.forge.gui.GuiService;
import shitbotteam.forge.item.ItemProvider;
import shitbotteam.forge.item.ItemService;
import shitbotteam.forge.model.ItemRef;
import shitbotteam.forge.model.Recipe;
import shitbotteam.forge.model.RecipeMaterial;
import shitbotteam.forge.util.PlaceholderUtil;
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
                plugin.sendMessage(sender, "command-usage",
                        Collections.singletonMap("label", label), false);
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
        ConfigSnapshot snapshot = plugin.getSnapshot();
        Map<String, String> headerPh = new LinkedHashMap<>(8);
        headerPh.put("mc", VersionUtil.versionString());
        headerPh.put("folia", plugin.formatBoolean(VersionUtil.isFolia()));
        headerPh.put("papi", plugin.formatBoolean(plugin.getPlaceholderHook().isAvailable()));
        headerPh.put("lang", snapshot.getLanguage());
        headerPh.put("recipes", String.valueOf(snapshot.getRecipesById().size()));
        headerPh.put("pages", String.valueOf(snapshot.getMaxPage()));
        plugin.sendMessage(sender, "providers-header", headerPh);

        String separator = snapshot.getMessage("providers-separator");
        String availableTpl = snapshot.getMessage("providers-entry-available");
        String unavailableTpl = snapshot.getMessage("providers-entry-unavailable");

        StringBuilder itemList = new StringBuilder();
        boolean first = true;
        for (ItemProvider provider : items.providers().values()) {
            if (!first) itemList.append(separator);
            String tpl = provider.isAvailable() ? availableTpl : unavailableTpl;
            itemList.append(PlaceholderUtil.apply(tpl, Collections.singletonMap("name", provider.displayName())));
            first = false;
        }
        plugin.sendMessage(sender, "providers-items", Collections.singletonMap("list", itemList.toString()));

        StringBuilder ecoList = new StringBuilder();
        first = true;
        for (EconomyProvider provider : economy.providers().values()) {
            if (!first) ecoList.append(separator);
            String tpl = provider.isAvailable() ? availableTpl : unavailableTpl;
            ecoList.append(PlaceholderUtil.apply(tpl, Collections.singletonMap("name", provider.displayName())));
            first = false;
        }
        plugin.sendMessage(sender, "providers-economy", Collections.singletonMap("list", ecoList.toString()));
        return true;
    }

    private String identifyKnown(ItemStack stack) {
        if (InventoryCompat.isAir(stack)) {
            return plugin.getSnapshot().getMessage("debug-air-item");
        }
        Set<ItemRef> refs = new LinkedHashSet<>();
        for (Recipe recipe : plugin.getSnapshot().getRecipesById().values()) {
            refs.add(recipe.getOutput());
            if (recipe.getDisplayItem() != null) refs.add(recipe.getDisplayItem());
            for (RecipeMaterial material : recipe.getMaterials()) refs.add(material.getItem());
        }
        for (ItemRef ref : refs) {
            if (items.matches(stack, ref)) return ref.toString();
        }
        return plugin.getSnapshot().getMessage("debug-unknown-item");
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
