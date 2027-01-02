package shitbotteam.forge.hook;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import shitbotteam.forge.ShitForgePlugin;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks GitHub Releases once asynchronously on server startup and caches the result.
 * Never downloads files or verifies signatures; admins joining only read the cached result.
 */
public final class UpdateChecker implements Listener {
    public static final String RELEASE_API_URL =
            "https://api.github.com/repos/ShitBot-Team/ShitForge/releases/latest";
    public static final String DEFAULT_RELEASE_URL =
            "https://github.com/ShitBot-Team/ShitForge/releases/latest";

    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 5000;
    private static final int MAX_RESPONSE_BYTES = 65536;
    private static final Pattern TAG_NAME_PATTERN =
            Pattern.compile("\"tag_name\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");
    private static final Pattern HTML_URL_PATTERN =
            Pattern.compile("\"html_url\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");

    private final ShitForgePlugin plugin;
    private final String currentVersion;
    private final AtomicBoolean checkedOnce = new AtomicBoolean(false);
    private volatile UpdateStatus cachedStatus = UpdateStatus.NONE;

    public UpdateChecker(ShitForgePlugin plugin) {
        this.plugin = plugin;
        String version = plugin.getDescription().getVersion();
        this.currentVersion = version == null ? "" : version.trim();
    }

    public UpdateStatus getCachedStatus() {
        return cachedStatus;
    }

    /**
     * Triggers a single asynchronous update check on startup if enabled in config.yml.
     * Subsequent calls (including during reloads) are ignored until the next server restart.
     */
    public void checkOnceOnStartup() {
        if (!checkedOnce.compareAndSet(false, true)) return;
        if (!plugin.getSnapshot().getConfig().getBoolean("update-check.enabled", true)) return;

        plugin.getScheduler().runAsync(() -> {
            UpdateStatus status = fetchLatestStatus();
            this.cachedStatus = status;
            if (!plugin.isEnabled()) return;
            logStatus(status);
        });
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (player == null || !player.hasPermission("shitforge.admin")) return;
        UpdateStatus status = cachedStatus;
        if (status.getState() != State.UPDATE_AVAILABLE) return;

        Map<String, String> placeholders = status.placeholders();
        plugin.getScheduler().runEntity(player, () -> {
            if (player.isOnline()) {
                plugin.sendMessage(player, "update-notify-admin", placeholders, false);
            }
        });
    }

    private void logStatus(UpdateStatus status) {
        switch (status.getState()) {
            case UPDATE_AVAILABLE:
                plugin.log(Level.WARNING, "log.update-available", status.placeholders());
                break;
            case UP_TO_DATE:
                plugin.log(Level.INFO, "log.update-latest", status.placeholders());
                break;
            case FAILED:
                plugin.log(Level.WARNING, "log.update-check-failed",
                        Collections.singletonMap("error", status.getError()));
                break;
            default:
                break;
        }
    }

    private UpdateStatus fetchLatestStatus() {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(RELEASE_API_URL);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "ShitForge/" + currentVersion);

            int code = conn.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                return UpdateStatus.failed(currentVersion, "HTTP " + code);
            }
            try (InputStream in = conn.getInputStream()) {
                String body = readUtf8Bounded(in, MAX_RESPONSE_BYTES);
                return parseReleaseJson(body, currentVersion);
            }
        } catch (Throwable t) {
            String message = t.getMessage();
            String error = (message == null || message.trim().isEmpty())
                    ? t.getClass().getSimpleName()
                    : message;
            return UpdateStatus.failed(currentVersion, error);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    static UpdateStatus parseReleaseJson(String json, String currentVersion) {
        if (json == null || json.trim().isEmpty()) {
            return UpdateStatus.failed(currentVersion, "Empty response");
        }
        String tag = extractJsonString(TAG_NAME_PATTERN, json);
        if (tag == null || tag.trim().isEmpty()) {
            return UpdateStatus.failed(currentVersion, "Missing tag_name");
        }
        String latest = normalizeVersion(tag);
        String current = normalizeVersion(currentVersion);
        String rawUrl = extractJsonString(HTML_URL_PATTERN, json);
        String downloadUrl = (rawUrl != null && rawUrl.startsWith("https://"))
                ? rawUrl
                : DEFAULT_RELEASE_URL;

        if (isNewerVersion(current, latest)) {
            return UpdateStatus.updateAvailable(current, latest, downloadUrl);
        }
        return UpdateStatus.upToDate(current, latest, downloadUrl);
    }

    static boolean isNewerVersion(String currentVersion, String latestVersion) {
        String current = normalizeVersion(currentVersion);
        String latest = normalizeVersion(latestVersion);
        if (current.isEmpty() || latest.isEmpty() || current.equalsIgnoreCase(latest)) {
            return false;
        }

        VersionParts cur = parseVersionParts(current);
        VersionParts lat = parseVersionParts(latest);
        if (!cur.numericValid || !lat.numericValid) {
            return false;
        }

        int max = Math.max(cur.numbers.size(), lat.numbers.size());
        for (int i = 0; i < max; i++) {
            int c = i < cur.numbers.size() ? cur.numbers.get(i) : 0;
            int l = i < lat.numbers.size() ? lat.numbers.get(i) : 0;
            if (l != c) return l > c;
        }
        // Treat a stable release (no pre-release suffix) as newer than a pre-release of the same numbers.
        return !cur.preRelease.isEmpty() && lat.preRelease.isEmpty();
    }

    private static VersionParts parseVersionParts(String normalized) {
        String withoutMeta = normalized;
        int plus = withoutMeta.indexOf('+');
        if (plus >= 0) withoutMeta = withoutMeta.substring(0, plus);

        String numericPart = withoutMeta;
        String preRelease = "";
        int dash = withoutMeta.indexOf('-');
        if (dash >= 0) {
            numericPart = withoutMeta.substring(0, dash);
            preRelease = withoutMeta.substring(dash + 1);
        }

        String[] rawSegments = numericPart.split("\\.");
        List<Integer> numbers = new ArrayList<>(rawSegments.length);
        for (String segment : rawSegments) {
            if (segment.isEmpty()) return VersionParts.invalid();
            try {
                numbers.add(Integer.parseInt(segment));
            } catch (NumberFormatException e) {
                return VersionParts.invalid();
            }
        }
        return new VersionParts(true, numbers, preRelease);
    }

    static String normalizeVersion(String raw) {
        if (raw == null) return "";
        String value = raw.trim();
        if (value.length() > 1 && (value.charAt(0) == 'v' || value.charAt(0) == 'V')) {
            char second = value.charAt(1);
            if (second >= '0' && second <= '9') {
                value = value.substring(1);
            }
        }
        return value;
    }

    private static String extractJsonString(Pattern pattern, String json) {
        Matcher matcher = pattern.matcher(json);
        if (!matcher.find()) return null;
        return unescapeJsonString(matcher.group(1));
    }

    private static String unescapeJsonString(String raw) {
        if (raw.indexOf('\\') < 0) return raw;
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c != '\\' || i + 1 >= raw.length()) {
                sb.append(c);
                continue;
            }
            char next = raw.charAt(++i);
            switch (next) {
                case '"': sb.append('"'); break;
                case '\\': sb.append('\\'); break;
                case '/': sb.append('/'); break;
                case 'b': sb.append('\b'); break;
                case 'f': sb.append('\f'); break;
                case 'n': sb.append('\n'); break;
                case 'r': sb.append('\r'); break;
                case 't': sb.append('\t'); break;
                case 'u':
                    if (i + 4 < raw.length()) {
                        String hex = raw.substring(i + 1, i + 5).toLowerCase(Locale.ROOT);
                        try {
                            sb.append((char) Integer.parseInt(hex, 16));
                            i += 4;
                        } catch (NumberFormatException ignored) {
                            sb.append("\\u");
                        }
                    } else {
                        sb.append("\\u");
                    }
                    break;
                default:
                    sb.append(next);
                    break;
            }
        }
        return sb.toString();
    }

    private static String readUtf8Bounded(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int total = 0;
        int read;
        while ((read = in.read(chunk)) != -1) {
            int allowed = Math.min(read, maxBytes - total);
            if (allowed > 0) {
                buffer.write(chunk, 0, allowed);
                total += allowed;
            }
            if (total >= maxBytes) break;
        }
        return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    }

    public enum State {
        NONE,
        UP_TO_DATE,
        UPDATE_AVAILABLE,
        FAILED
    }

    public static final class UpdateStatus {
        static final UpdateStatus NONE = new UpdateStatus(State.NONE, "", "", DEFAULT_RELEASE_URL, "");

        private final State state;
        private final String currentVersion;
        private final String latestVersion;
        private final String downloadUrl;
        private final String error;

        private UpdateStatus(State state, String currentVersion, String latestVersion,
                             String downloadUrl, String error) {
            this.state = state;
            this.currentVersion = currentVersion == null ? "" : currentVersion;
            this.latestVersion = latestVersion == null ? "" : latestVersion;
            this.downloadUrl = downloadUrl == null ? DEFAULT_RELEASE_URL : downloadUrl;
            this.error = error == null ? "" : error;
        }

        static UpdateStatus updateAvailable(String current, String latest, String url) {
            return new UpdateStatus(State.UPDATE_AVAILABLE, current, latest, url, "");
        }

        static UpdateStatus upToDate(String current, String latest, String url) {
            return new UpdateStatus(State.UP_TO_DATE, current, latest, url, "");
        }

        static UpdateStatus failed(String current, String error) {
            return new UpdateStatus(State.FAILED, current, "", DEFAULT_RELEASE_URL, error);
        }

        public State getState() { return state; }
        public String getCurrentVersion() { return currentVersion; }
        public String getLatestVersion() { return latestVersion; }
        public String getDownloadUrl() { return downloadUrl; }
        public String getError() { return error; }

        public Map<String, String> placeholders() {
            Map<String, String> ph = new LinkedHashMap<>(4);
            ph.put("current", currentVersion);
            ph.put("latest", latestVersion);
            ph.put("url", downloadUrl);
            return ph;
        }
    }

    private static final class VersionParts {
        final boolean numericValid;
        final List<Integer> numbers;
        final String preRelease;

        VersionParts(boolean numericValid, List<Integer> numbers, String preRelease) {
            this.numericValid = numericValid;
            this.numbers = numbers;
            this.preRelease = preRelease;
        }

        static VersionParts invalid() {
            return new VersionParts(false, Collections.emptyList(), "");
        }
    }
}
