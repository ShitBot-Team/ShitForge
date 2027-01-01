package shitbotteam.forge.config;

import shitbotteam.forge.ShitForgePlugin;
import shitbotteam.forge.compat.InventoryCompat;
import shitbotteam.forge.economy.EconomyService;
import shitbotteam.forge.item.ItemService;
import shitbotteam.forge.model.CurrencyCost;
import shitbotteam.forge.model.ItemRef;
import shitbotteam.forge.model.Recipe;
import shitbotteam.forge.model.RecipeMaterial;
import shitbotteam.forge.util.ColorUtil;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Validates recipes and GUI layouts asynchronously, then probes runtime item/economy hooks
 * on the global/main thread and reports results safely on the sender's owning region thread.
 */
public final class ConfigValidator {
    private static final int CHAT_ISSUE_LIMIT = 15;

    private ConfigValidator() {}

    public static void runCheck(ShitForgePlugin plugin, CommandSender sender) {
        ConfigSnapshot snapshot = plugin.getSnapshot();
        plugin.sendMessage(sender, "check-start", Collections.emptyMap());

        plugin.getScheduler().runAsync(() -> {
            Report report = validateStatic(snapshot);
            plugin.getScheduler().runGlobal(() -> {
                probeRuntime(snapshot, report, plugin.getItemService(), plugin.getEconomyService());
                deliverReport(plugin, snapshot, sender, report);
            });
        });
    }

    public static Report validateStatic(ConfigSnapshot snapshot) {
        List<Issue> issues = new ArrayList<>();
        Set<ItemRef> refs = new LinkedHashSet<>();
        Set<String> currencies = new LinkedHashSet<>();

        int total = snapshot.getRecipesById().size();
        int enabled = snapshot.getSortedRecipes().size();
        int disabled = total - enabled;
        int maxPage = snapshot.getMaxPage();

        YamlConfiguration mainGui = snapshot.getMainGui();
        int mainRows = mainGui.getInt("rows", 6);
        if (mainRows < 1 || mainRows > 6) {
            issues.add(Issue.warn("gui/main.yml", snapshot.formatMessage(
                    "check.issues.main-rows-clamped",
                    Collections.singletonMap("rows", String.valueOf(mainRows)),
                    "rows={rows} 超出 1-6，运行时将被钳制")));
        }
        int mainSize = Math.max(1, Math.min(6, mainRows)) * 9;
        List<Integer> recipeSlots = snapshot.parseSlots(mainGui.getString("recipe-slots", "0-44"), mainSize);
        if (recipeSlots.isEmpty()) {
            issues.add(Issue.error("gui/main.yml", snapshot.getMessage(
                    "check.issues.main-recipe-slots-empty",
                    "recipe-slots 为空或全部越界")));
        } else {
            Set<Integer> recipeSlotSet = new HashSet<>(recipeSlots);
            for (int page = 1; page <= maxPage; page++) {
                int count = snapshot.getRecipesForPage(page).size();
                if (count > recipeSlots.size()) {
                    issues.add(Issue.warn("gui/main.yml", snapshot.formatMessage(
                            "check.issues.main-page-overflow",
                            mapOf("page", String.valueOf(page),
                                    "count", String.valueOf(count),
                                    "capacity", String.valueOf(recipeSlots.size())),
                            "第 {page} 页有 {count} 个启用配方，超过 {capacity} 个槽位")));
                }
            }
            checkMainOverlap(snapshot, issues, recipeSlotSet, mainGui.getInt("previous-page.slot", -1), "previous-page");
            checkMainOverlap(snapshot, issues, recipeSlotSet, mainGui.getInt("next-page.slot", -1), "next-page");

            ConfigurationSection custom = mainGui.getConfigurationSection("custom-items");
            if (custom != null) {
                for (String key : custom.getKeys(false)) {
                    List<Integer> slots = snapshot.parseSlots(custom.getString(key + ".slots", ""), mainSize);
                    for (int slot : slots) {
                        if (recipeSlotSet.contains(slot)) {
                            issues.add(Issue.warn("gui/main.yml", snapshot.formatMessage(
                                    "check.issues.main-custom-overlap",
                                    mapOf("key", key, "slot", String.valueOf(slot)),
                                    "custom-items.{key} 与 recipe-slots 在槽位 {slot} 重叠")));
                            break;
                        }
                    }
                }
            }
        }

        for (Recipe recipe : snapshot.getSortedRecipes()) {
            String scope = "recipe:" + recipe.getId();
            refs.add(recipe.getOutput());
            if (recipe.getDisplayItem() != null) refs.add(recipe.getDisplayItem());
            for (RecipeMaterial mat : recipe.getMaterials()) refs.add(mat.getItem());
            for (CurrencyCost cost : recipe.getCosts()) currencies.add(cost.getProvider());

            if (!hasRecipeGuiFile(snapshot, recipe.getGuiFile())) {
                issues.add(Issue.warn(scope, snapshot.formatMessage(
                        "check.issues.recipe-gui-missing",
                        Collections.singletonMap("file", String.valueOf(recipe.getGuiFile())),
                        "缺少 gui-file: {file}（将仅使用 forge-default.yml）")));
            }

            MergedConfig gui = new MergedConfig(snapshot.getForgeDefault(), snapshot.getRecipeGui(recipe));
            int rows = gui.getInt("rows", 5);
            if (rows < 1 || rows > 6) {
                issues.add(Issue.warn(scope, snapshot.formatMessage(
                        "check.issues.recipe-rows-clamped",
                        Collections.singletonMap("rows", String.valueOf(rows)),
                        "GUI rows={rows} 超出 1-6，运行时将被钳制")));
            }
            int size = Math.max(1, Math.min(6, rows)) * 9;
            String maxSlot = String.valueOf(size - 1);

            int outputSlot = gui.getInt("output.slot", 13);
            if (outputSlot < 0 || outputSlot >= size) {
                issues.add(Issue.error(scope, snapshot.formatMessage(
                        "check.issues.recipe-output-oob",
                        mapOf("slot", String.valueOf(outputSlot), "max", maxSlot),
                        "output.slot={slot} 超出界面大小 0-{max}")));
            }

            List<Integer> materialSlots = snapshot.parseSlots(gui.getString("materials.slots", "20-24"), size);
            Set<Integer> materialSlotSet = new HashSet<>(materialSlots);
            if (recipe.getMaterials().size() > materialSlots.size()) {
                issues.add(Issue.warn(scope, snapshot.formatMessage(
                        "check.issues.recipe-material-overflow",
                        mapOf("count", String.valueOf(recipe.getMaterials().size()),
                                "capacity", String.valueOf(materialSlots.size())),
                        "材料数量 {count} 超过 materials.slots 容量 {capacity}")));
            }

            int forgeSlot = gui.getInt("forge-button.slot", -1);
            int backSlot = gui.getInt("back-button.slot", -1);
            if (forgeSlot >= size) {
                issues.add(Issue.warn(scope, snapshot.formatMessage(
                        "check.issues.recipe-button-oob",
                        mapOf("button", "forge-button", "slot", String.valueOf(forgeSlot), "max", maxSlot),
                        "{button}.slot={slot} 超出界面大小 0-{max}")));
            }
            if (backSlot >= size) {
                issues.add(Issue.warn(scope, snapshot.formatMessage(
                        "check.issues.recipe-button-oob",
                        mapOf("button", "back-button", "slot", String.valueOf(backSlot), "max", maxSlot),
                        "{button}.slot={slot} 超出界面大小 0-{max}")));
            }
            if (outputSlot >= 0 && materialSlotSet.contains(outputSlot)) {
                issues.add(Issue.warn(scope, snapshot.formatMessage(
                        "check.issues.recipe-output-materials-overlap",
                        Collections.singletonMap("slot", String.valueOf(outputSlot)),
                        "output.slot({slot}) 与 materials.slots 重叠")));
            }
            if (outputSlot >= 0 && outputSlot == forgeSlot) {
                issues.add(Issue.warn(scope, snapshot.formatMessage(
                        "check.issues.recipe-output-button-overlap",
                        mapOf("button", "forge-button", "slot", String.valueOf(outputSlot)),
                        "output.slot 与 {button}.slot 在槽位 {slot} 重叠")));
            }
            if (outputSlot >= 0 && outputSlot == backSlot) {
                issues.add(Issue.warn(scope, snapshot.formatMessage(
                        "check.issues.recipe-output-button-overlap",
                        mapOf("button", "back-button", "slot", String.valueOf(outputSlot)),
                        "output.slot 与 {button}.slot 在槽位 {slot} 重叠")));
            }
            if (forgeSlot >= 0 && materialSlotSet.contains(forgeSlot)) {
                issues.add(Issue.warn(scope, snapshot.formatMessage(
                        "check.issues.recipe-button-materials-overlap",
                        mapOf("button", "forge-button", "slot", String.valueOf(forgeSlot)),
                        "{button}.slot({slot}) 与 materials.slots 重叠")));
            }
            if (backSlot >= 0 && materialSlotSet.contains(backSlot)) {
                issues.add(Issue.warn(scope, snapshot.formatMessage(
                        "check.issues.recipe-button-materials-overlap",
                        mapOf("button", "back-button", "slot", String.valueOf(backSlot)),
                        "{button}.slot({slot}) 与 materials.slots 重叠")));
            }
            if (forgeSlot >= 0 && forgeSlot == backSlot) {
                issues.add(Issue.warn(scope, snapshot.formatMessage(
                        "check.issues.recipe-buttons-overlap",
                        Collections.singletonMap("slot", String.valueOf(forgeSlot)),
                        "forge-button.slot 与 back-button.slot 在槽位 {slot} 重叠")));
            }
        }

        return new Report(enabled, disabled, maxPage, issues, refs, currencies);
    }

    private static void probeRuntime(ConfigSnapshot snapshot, Report report, ItemService items, EconomyService economy) {
        for (ItemRef ref : report.refsToProbe) {
            if (!items.isAvailable(ref)) {
                report.issues.add(Issue.warn("item:" + ref, snapshot.formatMessage(
                        "check.issues.item-provider-unavailable",
                        Collections.singletonMap("provider", items.providerName(ref)),
                        "物品来源 {provider} 当前不可用")));
                continue;
            }
            ItemStack generated = items.generate(null, ref, 1);
            if (InventoryCompat.isAir(generated)) {
                if ("vanilla".equals(ref.getProvider())) {
                    report.issues.add(Issue.error("item:" + ref, snapshot.getMessage(
                            "check.issues.item-vanilla-invalid",
                            "原版材质无效或为 AIR")));
                } else {
                    report.issues.add(Issue.warn("item:" + ref, snapshot.getMessage(
                            "check.issues.item-generate-empty",
                            "无玩家上下文生成为空，请确认 ID 是否存在或依赖玩家变量")));
                }
            }
        }
        for (String provider : report.economyProviders) {
            if (!economy.isAvailable(provider)) {
                report.issues.add(Issue.warn("economy:" + provider, snapshot.getMessage(
                        "check.issues.economy-provider-unavailable",
                        "经济服务当前不可用")));
            }
        }
    }

    private static void deliverReport(ShitForgePlugin plugin, ConfigSnapshot snapshot, CommandSender sender, Report report) {
        int errors = report.errorCount();
        int warnings = report.warnCount();

        for (Issue issue : report.issues) {
            String line = "[Check][" + issue.scope + "] " + issue.message;
            if (issue.severity == Severity.ERROR) plugin.getLogger().severe(line);
            else plugin.getLogger().warning(line);
        }

        plugin.getScheduler().runSender(sender, () -> {
            String color = errors > 0 ? "&c" : (warnings > 0 ? "&e" : "&a");
            String summary = snapshot.formatMessage("check.summary",
                    mapOf("color", color,
                            "enabled", String.valueOf(report.enabledRecipes),
                            "disabled", String.valueOf(report.disabledRecipes),
                            "pages", String.valueOf(report.maxPage),
                            "errors", String.valueOf(errors),
                            "warnings", String.valueOf(warnings)),
                    "{color}校验完成&7：启用配方=&f{enabled} &7禁用=&f{disabled} &7页数=&f{pages} &7错误=&c{errors} &7警告=&e{warnings}");
            sender.sendMessage(ColorUtil.color(snapshot.getPrefix() + summary));

            String errorTag = snapshot.getMessage("check.tag-error", "&c[ERROR]");
            String warnTag = snapshot.getMessage("check.tag-warn", "&e[WARN]");
            int shown = Math.min(CHAT_ISSUE_LIMIT, report.issues.size());
            for (int i = 0; i < shown; i++) {
                Issue issue = report.issues.get(i);
                String tag = issue.severity == Severity.ERROR ? errorTag : warnTag;
                String line = snapshot.formatMessage("check.issue-line",
                        mapOf("tag", tag, "scope", issue.scope, "message", issue.message),
                        "&7- {tag} &f{scope}&7: {message}");
                sender.sendMessage(ColorUtil.color(line));
            }
            if (report.issues.size() > shown) {
                String more = snapshot.formatMessage("check.more",
                        Collections.singletonMap("count", String.valueOf(report.issues.size() - shown)),
                        "&7... 另有 {count} 条详情已输出到控制台。");
                sender.sendMessage(ColorUtil.color(more));
            }
        });
    }

    private static void checkMainOverlap(ConfigSnapshot snapshot, List<Issue> issues,
                                         Set<Integer> recipeSlots, int slot, String name) {
        if (slot >= 0 && recipeSlots.contains(slot)) {
            issues.add(Issue.warn("gui/main.yml", snapshot.formatMessage(
                    "check.issues.main-slot-overlap",
                    mapOf("name", name, "slot", String.valueOf(slot)),
                    "{name}.slot({slot}) 与 recipe-slots 重叠")));
        }
    }

    private static Map<String, String> mapOf(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>(pairs.length / 2);
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private static boolean hasRecipeGuiFile(ConfigSnapshot snapshot, String guiFile) {
        if (guiFile == null || guiFile.isEmpty()) return false;
        if (snapshot.getRecipeGuis().containsKey(guiFile)) return true;
        return !guiFile.toLowerCase(Locale.ROOT).endsWith(".yml")
                && snapshot.getRecipeGuis().containsKey(guiFile + ".yml");
    }

    public enum Severity { ERROR, WARN }

    public static final class Issue {
        private final Severity severity;
        private final String scope;
        private final String message;

        private Issue(Severity severity, String scope, String message) {
            this.severity = severity;
            this.scope = scope;
            this.message = message;
        }

        static Issue error(String scope, String message) { return new Issue(Severity.ERROR, scope, message); }
        static Issue warn(String scope, String message) { return new Issue(Severity.WARN, scope, message); }

        public Severity getSeverity() { return severity; }
        public String getScope() { return scope; }
        public String getMessage() { return message; }
    }

    public static final class Report {
        private final int enabledRecipes;
        private final int disabledRecipes;
        private final int maxPage;
        private final List<Issue> issues;
        private final Set<ItemRef> refsToProbe;
        private final Set<String> economyProviders;

        private Report(int enabledRecipes, int disabledRecipes, int maxPage,
                       List<Issue> issues, Set<ItemRef> refsToProbe, Set<String> economyProviders) {
            this.enabledRecipes = enabledRecipes;
            this.disabledRecipes = disabledRecipes;
            this.maxPage = maxPage;
            this.issues = issues;
            this.refsToProbe = Collections.unmodifiableSet(refsToProbe);
            this.economyProviders = Collections.unmodifiableSet(economyProviders);
        }

        public int getEnabledRecipes() { return enabledRecipes; }
        public int getDisabledRecipes() { return disabledRecipes; }
        public int getMaxPage() { return maxPage; }
        public List<Issue> getIssues() { return issues; }
        public Set<ItemRef> getRefsToProbe() { return refsToProbe; }
        public Set<String> getEconomyProviders() { return economyProviders; }

        public int errorCount() {
            int count = 0;
            for (Issue issue : issues) if (issue.severity == Severity.ERROR) count++;
            return count;
        }

        public int warnCount() {
            int count = 0;
            for (Issue issue : issues) if (issue.severity == Severity.WARN) count++;
            return count;
        }
    }
}
