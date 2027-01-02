package shitbotteam.forge.forge;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import java.util.logging.Logger;

/**
 * Non-blocking asynchronous audit log writer for forge transactions.
 * Keeps all disk I/O completely off server tick / region threads.
 */
public final class AuditLogger {
    private static final String STOP_SENTINEL = "\0STOP\0";

    private final File logDir;
    private final Logger logger;
    private final BlockingQueue<String> queue = new LinkedBlockingQueue<>(4096);
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final Thread worker;
    private volatile BiFunction<String, Map<String, String>, String> messageFormatter;

    public AuditLogger(File dataFolder, Logger logger) {
        this.logDir = new File(dataFolder, "logs");
        this.logger = logger;
        this.worker = new Thread(this::drainLoop, "ShitForge-AuditLogger");
        this.worker.setDaemon(true);
    }

    public void setMessageFormatter(BiFunction<String, Map<String, String>, String> messageFormatter) {
        this.messageFormatter = messageFormatter;
    }

    public void start() {
        if (running.compareAndSet(false, true)) {
            this.worker.start();
        }
    }

    public void log(String playerName, String recipeId, String status, String detail) {
        if (!running.get()) return;
        String entry = formatLine(playerName, recipeId, status, detail);
        // Drop rather than blocking the server thread if disk falls far behind.
        queue.offer(entry);
    }

    public void shutdown() {
        if (!running.compareAndSet(true, false)) return;
        if (!queue.offer(STOP_SENTINEL)) {
            worker.interrupt();
        }
        try {
            worker.join(3000L);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private void drainLoop() {
        SimpleDateFormat dayFmt = new SimpleDateFormat("yyyy-MM-dd");
        SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm:ss");
        String currentDay = "";
        BufferedWriter writer = null;

        try {
            while (true) {
                String entry = queue.poll(500L, TimeUnit.MILLISECONDS);
                if (entry == null) {
                    if (writer != null) writer.flush();
                    if (!running.get() && queue.isEmpty()) break;
                    continue;
                }
                if (STOP_SENTINEL.equals(entry)) break;

                Date now = new Date();
                String day = dayFmt.format(now);
                if (!day.equals(currentDay) || writer == null) {
                    closeQuietly(writer);
                    writer = openDailyWriter(day);
                    currentDay = day;
                }
                if (writer != null) {
                    writer.write('[');
                    writer.write(timeFmt.format(now));
                    writer.write("] ");
                    writer.write(entry);
                    writer.newLine();
                    if (queue.isEmpty()) writer.flush();
                }
            }
            // Drain any remaining entries queued right before shutdown.
            String remaining;
            while ((remaining = queue.poll()) != null) {
                if (STOP_SENTINEL.equals(remaining) || writer == null) continue;
                writer.write('[');
                writer.write(timeFmt.format(new Date()));
                writer.write("] ");
                writer.write(remaining);
                writer.newLine();
            }
            if (writer != null) writer.flush();
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            logger.warning(formatLog("log.audit-write-failed",
                    Collections.singletonMap("error", String.valueOf(e.getMessage()))));
        } finally {
            closeQuietly(writer);
        }
    }

    private BufferedWriter openDailyWriter(String day) {
        try {
            if (!logDir.exists()) logDir.mkdirs();
            File file = new File(logDir, "forge-" + day + ".log");
            return new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file, true), StandardCharsets.UTF_8));
        } catch (IOException e) {
            logger.warning(formatLog("log.audit-open-failed",
                    Collections.singletonMap("error", String.valueOf(e.getMessage()))));
            return null;
        }
    }

    private String formatLog(String key, Map<String, String> placeholders) {
        BiFunction<String, Map<String, String>, String> formatter = messageFormatter;
        if (formatter != null) return formatter.apply(key, placeholders);
        String error = placeholders.get("error");
        return error == null ? key : key + ": " + error;
    }

    private static String formatLine(String player, String recipeId, String status, String detail) {
        StringBuilder sb = new StringBuilder(96);
        sb.append(status).append(" | player=").append(player)
                .append(" | recipe=").append(recipeId);
        if (detail != null && !detail.isEmpty()) sb.append(" | ").append(detail);
        return sb.toString();
    }

    private static void closeQuietly(BufferedWriter writer) {
        if (writer == null) return;
        try {
            writer.close();
        } catch (IOException ignored) {
        }
    }
}
