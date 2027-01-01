package shitbotteam.forge.command;

import shitbotteam.forge.ShitForgePlugin;
import shitbotteam.forge.gui.GuiService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.List;

/**
 * Dynamically registered fixed-page command (/forge1 .. /forgeN).
 */
public final class ForgePageCommand extends Command {
    private final ShitForgePlugin plugin;
    private final GuiService gui;
    private final int page;
    private final String pagePermission;

    public ForgePageCommand(ShitForgePlugin plugin,
                            GuiService gui,
                            String name,
                            List<String> aliases,
                            int page,
                            String pagePermission) {
        super(name,
                plugin.getSnapshot().formatMessage(
                        "page-command-description",
                        Collections.singletonMap("page", String.valueOf(page)),
                        "独立打开锻造界面第{page}页"),
                "/" + name,
                aliases == null ? Collections.emptyList() : aliases);
        this.plugin = plugin;
        this.gui = gui;
        this.page = page;
        this.pagePermission = pagePermission == null ? "" : pagePermission.trim();
    }

    @Override
    public boolean execute(CommandSender sender, String commandLabel, String[] args) {
        if (!(sender instanceof Player)) {
            plugin.sendMessage(sender, "player-only", Collections.emptyMap());
            return true;
        }
        Player player = (Player) sender;
        if (!player.hasPermission("shitforge.use")
                || (!pagePermission.isEmpty() && !player.hasPermission(pagePermission))) {
            plugin.sendMessage(player, "no-permission", Collections.emptyMap());
            return true;
        }
        gui.openMainFixed(player, page);
        return true;
    }
}
