package com.shitbot.shitforge.compat;

import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * Unified task dispatcher for Bukkit/Spigot/Paper (1.7.10-26.3) and Folia.
 * Uses direct BukkitScheduler API when not running on Folia, and cached reflection on Folia.
 */
public final class SchedulerAdapter {
    private final Plugin plugin;
    private final boolean folia;
    private final Object asyncScheduler;
    private final Method asyncRunNow;
    private final Object globalScheduler;
    private final Method globalExecute;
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

            Method getGlobal = ReflectUtil.findMethod(server.getClass(), "getGlobalRegionScheduler");
            this.globalScheduler = ReflectUtil.invoke(getGlobal, server);
            this.globalExecute = this.globalScheduler == null
                    ? null
                    : ReflectUtil.findMethod(this.globalScheduler.getClass(), "execute", Plugin.class, Runnable.class);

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
            this.globalScheduler = null;
            this.globalExecute = null;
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
                ReflectUtil.invoke(entityRun, scheduler, plugin, consumer, null);
                return;
            }
        }
        runGlobal(task);
    }

    private boolean isGlobalThread() {
        Object result = ReflectUtil.invoke(isGlobalTickThread, null);
        return Boolean.TRUE.equals(result);
    }

    private boolean isOwnedByCurrentRegion(Entity entity) {
        Object result = ReflectUtil.invoke(isOwnedByEntity, null, entity);
        return Boolean.TRUE.equals(result);
    }
}
