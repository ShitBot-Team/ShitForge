package shitbotteam.forge.command;

import shitbotteam.forge.ShitForgePlugin;
import shitbotteam.forge.compat.ReflectUtil;
import shitbotteam.forge.gui.GuiService;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.configuration.file.YamlConfiguration;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.regex.Pattern;

/**
 * Registers dynamic fixed-page commands (/forge1..N) at runtime.
 * Prefers Paper's Bukkit#getCommandMap() / CommandMap#getKnownCommands() APIs
 * and falls back to cached reflection on Spigot/CraftBukkit/legacy servers.
 */
public final class PageCommandManager {
    private static final Pattern SAFE_LABEL = Pattern.compile("[a-z0-9_-]+");
    private static final Method BUKKIT_GET_COMMAND_MAP =
            ReflectUtil.findMethod(Bukkit.class, "getCommandMap");
    private static final Method COMMAND_MAP_GET_KNOWN =
            ReflectUtil.findMethod(CommandMap.class, "getKnownCommands");

    private final ShitForgePlugin plugin;
    private final GuiService gui;
    private final Set<Command> registered = new LinkedHashSet<>();
    private CommandMap cachedCommandMap;
    private Method cachedSyncCommands;
    private boolean syncCommandsResolved;

    public PageCommandManager(ShitForgePlugin plugin, GuiService gui) {
        this.plugin = plugin;
        this.gui = gui;
    }

    public void reload() {
        unregisterAll();

        YamlConfiguration config = plugin.getSnapshot().getConfig();
        if (!config.getBoolean("page-commands.enabled", true)) return;

        CommandMap map = commandMap();
        if (map == null) {
            plugin.log(Level.SEVERE, "log.page-command-no-map", Collections.emptyMap());
            return;
        }

        int pages = gui.getConfiguredMainPageCount();
        String commandFormat = config.getString("page-commands.command-format", "forge{page}");
        if (pages > 1 && (commandFormat == null || !commandFormat.contains("{page}"))) {
            plugin.log(Level.SEVERE, "log.page-command-format-missing-page", Collections.emptyMap());
            return;
        }
        List<String> aliasFormats = config.contains("page-commands.alias-formats")
                ? config.getStringList("page-commands.alias-formats")
                : Collections.singletonList("dz{page}");
        String permissionFormat = config.getString("page-commands.permission-format", "");

        String fallbackPrefix = plugin.getName().toLowerCase(Locale.ROOT);
        int success = 0;
        for (int page = 1; page <= pages; page++) {
            String name = format(commandFormat, page);
            if (!validLabel(name)) {
                Map<String, String> ph = new LinkedHashMap<>(2);
                ph.put("page", String.valueOf(page));
                ph.put("name", name);
                plugin.log(Level.WARNING, "log.page-command-invalid-name", ph);
                continue;
            }
            List<String> aliases = new ArrayList<>();
            for (String aliasFormat : aliasFormats) {
                String alias = format(aliasFormat, page);
                if (validLabel(alias) && !alias.equals(name) && !aliases.contains(alias)) {
                    aliases.add(alias);
                }
            }
            String permission = format(permissionFormat, page);
            ForgePageCommand command = new ForgePageCommand(plugin, gui, name, aliases, page, permission);
            boolean primary = map.register(fallbackPrefix, command);
            registered.add(command);
            success++;
            if (!primary) {
                Map<String, String> ph = new LinkedHashMap<>(2);
                ph.put("name", name);
                ph.put("prefix", fallbackPrefix);
                plugin.log(Level.WARNING, "log.page-command-conflict", ph);
            }
        }
        syncCommands();
        Map<String, String> ph = new LinkedHashMap<>(2);
        ph.put("count", String.valueOf(success));
        ph.put("pages", String.valueOf(pages));
        plugin.log(Level.INFO, "log.page-commands-registered", ph);
    }

    public void unregisterAll() {
        if (registered.isEmpty()) return;
        CommandMap map = commandMap();
        if (map == null) {
            registered.clear();
            return;
        }
        Map<String, Command> known = knownCommands(map);
        if (known != null) {
            Iterator<Map.Entry<String, Command>> it = known.entrySet().iterator();
            while (it.hasNext()) {
                if (registered.contains(it.next().getValue())) it.remove();
            }
        }
        for (Command command : registered) {
            try {
                command.unregister(map);
            } catch (Throwable ignored) {
            }
        }
        registered.clear();
        syncCommands();
    }

    private CommandMap commandMap() {
        if (cachedCommandMap != null) return cachedCommandMap;
        Object value = ReflectUtil.invoke(BUKKIT_GET_COMMAND_MAP, null);
        if (value instanceof CommandMap) {
            cachedCommandMap = (CommandMap) value;
            return cachedCommandMap;
        }
        Server server = Bukkit.getServer();
        if (server != null) {
            Method method = ReflectUtil.findMethod(server.getClass(), "getCommandMap");
            value = ReflectUtil.invoke(method, server);
            if (value instanceof CommandMap) cachedCommandMap = (CommandMap) value;
        }
        return cachedCommandMap;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Command> knownCommands(CommandMap map) {
        if (COMMAND_MAP_GET_KNOWN != null) {
            Object value = ReflectUtil.invoke(COMMAND_MAP_GET_KNOWN, map);
            if (value instanceof Map) return (Map<String, Command>) value;
        }
        Field field = ReflectUtil.findDeclaredField(map.getClass(), "knownCommands");
        Object value = ReflectUtil.getFieldValue(field, map);
        return value instanceof Map ? (Map<String, Command>) value : null;
    }

    private void syncCommands() {
        Server server = Bukkit.getServer();
        if (server == null) return;
        if (!syncCommandsResolved) {
            syncCommandsResolved = true;
            cachedSyncCommands = ReflectUtil.findMethod(server.getClass(), "syncCommands");
        }
        if (cachedSyncCommands != null) {
            ReflectUtil.invoke(cachedSyncCommands, server);
        }
    }

    private static String format(String raw, int page) {
        if (raw == null) return "";
        return raw.replace("{page}", String.valueOf(page)).trim().toLowerCase(Locale.ROOT);
    }

    private static boolean validLabel(String label) {
        return label != null && !label.isEmpty() && SAFE_LABEL.matcher(label).matches();
    }
}
