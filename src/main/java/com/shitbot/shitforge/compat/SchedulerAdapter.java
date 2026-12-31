package com.shitbot.shitforge.compat;

import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * Unified task dispatcher for Bukkit/Spigot/Paper (1.7.10-26.3) and Folia.
 * Uses direct BukkitScheduler API on non-Folia servers and cached reflection on Folia.
 */
public final class SchedulerAdapter {
    private static final Runnable NO_OP = () -> {};

    private final Plugin plugin;
    private final boolean folia;
    private final Object asyncScheduler;
    private final Method asyncRunNow;
    private final Method asyncCancelTasks;
    private final Object globalScheduler;
    private final Method globalExecute;
    private final Method globalCancelTasks;
    private final Method entityGetScheduler;
    private final Method entityRun;
    private final Method isGlobalTickThread;
    private final Method isOwnedByEntity;

    public SchedulerAdapter(Plugin plugin) {
        this.plugin = plugin;
        this.folia = VersionUtil.isFolia();
        if (this.folia) {
            Server server = Bukkit.getServer();
            Method getAsync = ReflectUtil.findMethod(server.getClass(), "getAsyncScheduler");
            this.asyncScheduler = ReflectUtil.invoke(getAsync, server);
            this.asyncRunNow = this.asyncScheduler == null
                    ? null
                    : ReflectUtil.findMethod(this.asyncScheduler.getClass(), "runNow", Plugin.class, Consumer.class);
            this.asyncCancelTasks = this.asyncScheduler == null
                    ? null
                    : ReflectUtil.findMethod(this.asyncScheduler.getClass(), "cancelTasks", Plugin.class);

            Method getGlobal = ReflectUtil.findMethod(server.getClass(), "getGlobalRegionScheduler");
            this.globalScheduler = ReflectUtil.invoke(getGlobal, server);
            this.globalExecute = this.globalScheduler == null
                    ? null
                    : ReflectUtil.findMethod(this.globalScheduler.getClass(), "execute", Plugin.class, Runnable.class);
            this.globalCancelTasks = this.globalScheduler == null
                    ? null
                    : ReflectUtil.findMethod(this.globalScheduler.getClass(), "cancelTasks", Plugin.class);

            this.entityGetScheduler = ReflectUtil.findMethod(Entity.class, "getScheduler");
            Class<?> entitySchedulerClass = ReflectUtil.findClass("io.papermc.paper.threadedregions.scheduler.EntityScheduler");
            this.entityRun = entitySchedulerClass == null
                    ? null
                    : ReflectUtil.findMethod(entitySchedulerClass, "run", Plugin.class, Consumer.class, Runnable.class);

            this.isGlobalTickThread = ReflectUtil.findMethod(Bukkit.class, "isGlobalTickThread");
            this.isOwnedByEntity = ReflectUtil.findMethod(Bukkit.class, "isOwnedByCurrentRegion", Entity.class);
        } else {
            this.asyncScheduler = null;
            this.asyncRunNow = null;
            this.asyncCancelTasks = null;
            this.globalScheduler = null;
            this.globalExecute = null;
            this.globalCancelTasks = null;
            this.entityGetScheduler = null;
            this.entityRun = null;
            this.isGlobalTickThread = null;
            this.isOwnedByEntity = null;
        }
    }

    public boolean isFolia() { return folia; }

    public void runAsync(Runnable task) {
        if (task == null) return;
        if (folia && asyncScheduler != null && asyncRunNow != null) {
            Consumer<Object> consumer = ignored -> task.run();
            ReflectUtil.invoke(asyncRunNow, asyncScheduler, plugin, consumer);
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, task);
    }

    public void runGlobal(Runnable task) {
        if (task == null) return;
        if (folia && globalScheduler != null && globalExecute != null) {
            if (isGlobalThread()) {
                task.run();
            } else {
                ReflectUtil.invoke(globalExecute, globalScheduler, plugin, task);
            }
            return;
        }
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    public void runEntity(Entity entity, Runnable task) {
        if (entity == null || task == null) return;
        if (folia && entityGetScheduler != null && entityRun != null) {
            if (isOwnedByCurrentRegion(entity)) {
                task.run();
                return;
            }
            Object scheduler = ReflectUtil.invoke(entityGetScheduler, entity);
            if (scheduler != null) {
                Consumer<Object> consumer = ignored -> task.run();
                ReflectUtil.invoke(entityRun, scheduler, plugin, consumer, NO_OP);
                return;
            }
        }
        runGlobal(task);
    }

    /**
     * Always defers the task to a later tick on the entity's owning thread (never runs inline).
     * Required for work that must not happen inside the current event, such as opening or
     * closing inventories from an {@code InventoryClickEvent} handler.
     */
    public void runEntityNextTick(Entity entity, Runnable task) {
        if (entity == null || task == null) return;
        if (folia) {
            Object scheduler = entityGetScheduler == null ? null : ReflectUtil.invoke(entityGetScheduler, entity);
            if (scheduler != null && entityRun != null) {
                Consumer<Object> consumer = ignored -> task.run();
                ReflectUtil.invoke(entityRun, scheduler, plugin, consumer, NO_OP);
            }
            // Entity scheduler unavailable or entity retired: drop the task rather than
            // touching the entity from a thread that does not own it.
            return;
        }
        Bukkit.getScheduler().runTask(plugin, task);
    }

    /**
     * Dispatches feedback on the sender's owning region thread (EntityScheduler for online players,
     * GlobalRegionScheduler/main thread for console or non-entity senders).
     */
    public void runSender(CommandSender sender, Runnable task) {
        if (sender == null || task == null) return;
        if (sender instanceof Player) {
            Player player = (Player) sender;
            if (!player.isOnline()) return;
            runEntity(player, () -> {
                if (player.isOnline()) task.run();
            });
            return;
        }
        if (sender instanceof Entity) {
            runEntity((Entity) sender, task);
            return;
        }
        runGlobal(task);
    }

    public void cancelAll() {
        if (folia) {
            if (asyncScheduler != null && asyncCancelTasks != null) {
                ReflectUtil.invoke(asyncCancelTasks, asyncScheduler, plugin);
            }
            if (globalScheduler != null && globalCancelTasks != null) {
                ReflectUtil.invoke(globalCancelTasks, globalScheduler, plugin);
            }
            return;
        }
        Bukkit.getScheduler().cancelTasks(plugin);
    }

    private boolean isGlobalThread() {
        return Boolean.TRUE.equals(ReflectUtil.invoke(isGlobalTickThread, null));
    }

    private boolean isOwnedByCurrentRegion(Entity entity) {
        return Boolean.TRUE.equals(ReflectUtil.invoke(isOwnedByEntity, null, entity));
    }
}
