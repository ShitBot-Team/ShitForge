package shitbotteam.forge;

import shitbotteam.forge.command.ForgeCommand;
import shitbotteam.forge.command.PageCommandManager;
import shitbotteam.forge.compat.InventoryCompat;
import shitbotteam.forge.compat.SchedulerAdapter;
import shitbotteam.forge.compat.VersionUtil;
import shitbotteam.forge.config.ConfigManager;
import shitbotteam.forge.config.ConfigSnapshot;
import shitbotteam.forge.economy.EconomyService;
import shitbotteam.forge.forge.AuditLogger;
import shitbotteam.forge.forge.ForgeService;
import shitbotteam.forge.gui.GuiListener;
import shitbotteam.forge.gui.GuiService;
import shitbotteam.forge.gui.ShitForgeHolder;
import shitbotteam.forge.hook.PlaceholderHook;
import shitbotteam.forge.item.ItemService;
import shitbotteam.forge.util.ColorUtil;
import shitbotteam.forge.util.PlaceholderUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ShitForgePlugin extends JavaPlugin {
    private volatile ConfigSnapshot snapshot;
    private SchedulerAdapter scheduler;
    private ConfigManager configManager;
    private AuditLogger auditLogger;
    private ItemService itemService;
    private EconomyService economyService;
    private PlaceholderHook placeholderHook;
    private GuiService guiService;
    private ForgeService forgeService;
    private PageCommandManager pageCommandManager;

    @Override
    public void onEnable() {
        scheduler = new SchedulerAdapter(this);
        configManager = new ConfigManager(this);
        configManager.ensureDefaults();
        snapshot = configManager.loadFromDisk();

        auditLogger = new AuditLogger(getDataFolder(), getLogger());
        if (snapshot.isAuditLogEnabled()) auditLogger.start();

        itemService = new ItemService();
        economyService = new EconomyService();
        placeholderHook = new PlaceholderHook();
        placeholderHook.registerExpansion(this);

        forgeService = new ForgeService(this, itemService, economyService, auditLogger);
        guiService = new GuiService(this, itemService, economyService, placeholderHook);

        Bukkit.getPluginManager().registerEvents(economyService, this);
        Bukkit.getPluginManager().registerEvents(new GuiListener(this, guiService, forgeService), this);

        ForgeCommand executor = new ForgeCommand(this, guiService, itemService, economyService);
        PluginCommand command = getCommand("forge");
        if (command != null) {
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }

        pageCommandManager = new PageCommandManager(this, guiService);
        pageCommandManager.reload();

        getLogger().info("ShitForge 已启用 | MC=" + VersionUtil.versionString()
                + ", Folia=" + scheduler.isFolia()
                + ", Lang=" + snapshot.getLanguage()
                + ", 配方=" + snapshot.getRecipesById().size()
                + ", Vault=" + economyService.providerName()
                + ", PAPI=" + placeholderHook.isAvailable());
    }

    @Override
    public void onDisable() {
        closeOpenGuis();
        if (pageCommandManager != null) pageCommandManager.unregisterAll();
        if (placeholderHook != null) placeholderHook.unregisterExpansion();
        if (scheduler != null) scheduler.cancelAll();
        if (auditLogger != null) auditLogger.shutdown();
    }

    /**
     * Closes every open ShitForge GUI before listeners are unregistered; otherwise players could
     * take the display items (including real RPG output previews) out of an unprotected inventory.
     */
    private void closeOpenGuis() {
        // Folia forbids touching players from the disabling thread; Folia does not support
        // runtime plugin reloads, so GUIs only outlive the plugin during full shutdown there.
        if (scheduler == null || scheduler.isFolia()) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                Inventory top = InventoryCompat.openTopInventory(player);
                if (top != null && top.getHolder() instanceof ShitForgeHolder) {
                    player.closeInventory();
                }
            } catch (Throwable t) {
                getLogger().warning("关闭 " + player.getName() + " 的锻造界面失败: " + t.getMessage());
            }
        }
    }

    public ConfigSnapshot getSnapshot() { return snapshot; }
    public SchedulerAdapter getScheduler() { return scheduler; }
    public ItemService getItemService() { return itemService; }
    public EconomyService getEconomyService() { return economyService; }
    public PlaceholderHook getPlaceholderHook() { return placeholderHook; }
    public GuiService getGuiService() { return guiService; }
    public ForgeService getForgeService() { return forgeService; }

    public void reloadAll(CommandSender sender) {
        sendMessage(sender, "reload-start", Collections.emptyMap());
        if (!snapshot.isAsyncReload()) {
            try {
                applyReload(configManager.loadFromDisk(), sender);
            } catch (Throwable t) {
                getLogger().severe("配置重载失败: " + t.getMessage());
                sendMessage(sender, "reload-fail", Collections.emptyMap());
            }
            return;
        }

        scheduler.runAsync(() -> {
            try {
                ConfigSnapshot loaded = configManager.loadFromDisk();
                scheduler.runGlobal(() -> applyReload(loaded, sender));
            } catch (Throwable t) {
                getLogger().severe("异步读取配置失败: " + t.getMessage());
                scheduler.runSender(sender, () -> sendMessage(sender, "reload-fail", Collections.emptyMap()));
            }
        });
    }

    private void applyReload(ConfigSnapshot loaded, CommandSender sender) {
        this.snapshot = loaded;
        if (loaded.isAuditLogEnabled()) auditLogger.start();
        itemService.refreshHooks();
        economyService.refresh();
        if (pageCommandManager != null) pageCommandManager.reload();
        Map<String, String> ph = new LinkedHashMap<>(2);
        ph.put("count", String.valueOf(loaded.getRecipesById().size()));
        // Dispatch player feedback on their owning entity region thread (required on Folia).
        scheduler.runSender(sender, () -> sendMessage(sender, "reload-ok", ph));
    }

    public void sendMessage(CommandSender sender, String key, Map<String, String> placeholders) {
        ConfigSnapshot current = snapshot;
        if (current == null || sender == null) return;
        String raw = current.getMessages().getString(key);
        if (raw == null) {
            raw = current.formatMessage("missing-message",
                    Collections.singletonMap("key", key), "&c缺少消息配置: {key}");
        }
        String text = current.getPrefix() + PlaceholderUtil.apply(raw, placeholders);
        if (sender instanceof Player && current.isPlaceholdersEnabled()) {
            text = placeholderHook.apply((Player) sender, text);
        }
        sender.sendMessage(ColorUtil.color(text));
    }
}
