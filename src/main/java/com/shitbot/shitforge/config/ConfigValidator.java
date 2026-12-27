package com.shitbot.shitforge.config;

import com.shitbot.shitforge.ShitForgePlugin;
import com.shitbot.shitforge.compat.InventoryCompat;
import com.shitbot.shitforge.economy.EconomyService;
import com.shitbot.shitforge.item.ItemService;
import com.shitbot.shitforge.model.CurrencyCost;
import com.shitbot.shitforge.model.ItemRef;
import com.shitbot.shitforge.model.Recipe;
import com.shitbot.shitforge.model.RecipeMaterial;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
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
                probeRuntime(report, plugin.getItemService(), plugin.getEconomyService());
                deliverReport(plugin, sender, report);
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
            issues.add(Issue.warn("gui/main.yml", "rows=" + mainRows + " 超出 1-6，运行时将被钳制"));
        }
        int mainSize = Math.max(1, Math.min(6, mainRows)) * 9;
        List<Integer> recipeSlots = snapshot.parseSlots(mainGui.getString("recipe-slots", "0-44"), mainSize);
        if (recipeSlots.isEmpty()) {
            issues.add(Issue.error("gui/main.yml", "recipe-slots 为空或全部越界"));
        } else {
            Set<Integer> recipeSlotSet = new HashSet<>(recipeSlots);
            for (int page = 1; page <= maxPage; page++) {
                int count = snapshot.getRecipesForPage(page).size();
                if (count > recipeSlots.size()) {
                    issues.add(Issue.warn("gui/main.yml",
                            "第 " + page + " 页有 " + count + " 个启用配方，超过 " + recipeSlots.size() + " 个槽位"));
                }
            }
            checkMainOverlap(issues, recipeSlotSet, mainGui.getInt("previous-page.slot", -1), "previous-page");
            checkMainOverlap(issues, recipeSlotSet, mainGui.getInt("next-page.slot", -1), "next-page");

            ConfigurationSection custom = mainGui.getConfigurationSection("custom-items");
            if (custom != null) {
                for (String key : custom.getKeys(false)) {
                    List<Integer> slots = snapshot.parseSlots(custom.getString(key + ".slots", ""), mainSize);
                    for (int slot : slots) {
                        if (recipeSlotSet.contains(slot)) {
                            issues.add(Issue.warn("gui/main.yml",
                                    "custom-items." + key + " 与 recipe-slots 在槽位 " + slot + " 重叠"));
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
                issues.add(Issue.warn(scope, "缺少 gui-file: " + recipe.getGuiFile() + "（将仅使用 forge-default.yml）"));
            }

            MergedConfig gui = new MergedConfig(snapshot.getForgeDefault(), snapshot.getRecipeGui(recipe));
            int rows = gui.getInt("rows", 5);
            if (rows < 1 || rows > 6) {
                issues.add(Issue.warn(scope, "GUI rows=" + rows + " 超出 1-6，运行时将被钳制"));
            }
            int size = Math.max(1, Math.min(6, rows)) * 9;

            int outputSlot = gui.getInt("output.slot", 13);
            if (outputSlot < 0 || outputSlot >= size) {
                issues.add(Issue.error(scope, "output.slot=" + outputSlot + " 超出界面大小 0-" + (size - 1)));
            }

            List<Integer> materialSlots = snapshot.parseSlots(gui.getString("materials.slots", "20-24"), size);
            Set<Integer> materialSlotSet = new HashSet<>(materialSlots);
            if (recipe.getMaterials().size() > materialSlots.size()) {
                issues.add(Issue.warn(scope,
                        "材料数量 " + recipe.getMaterials().size() + " 超过 materials.slots 容量 " + materialSlots.size()));
            }

            int forgeSlot = gui.getInt("forge-button.slot", -1);
            int backSlot = gui.getInt("back-button.slot", -1);
            if (forgeSlot >= size) {
                issues.add(Issue.warn(scope, "forge-button.slot=" + forgeSlot + " 超出界面大小 0-" + (size - 1)));
            }
            if (backSlot >= size) {
                issues.add(Issue.warn(scope, "back-button.slot=" + backSlot + " 超出界面大小 0-" + (size - 1)));
            }
            if (outputSlot >= 0 && materialSlotSet.contains(outputSlot)) {
                issues.add(Issue.warn(scope, "output.slot(" + outputSlot + ") 与 materials.slots 重叠"));
            }
            if (outputSlot >= 0 && outputSlot == forgeSlot) {
                issues.add(Issue.warn(scope, "output.slot 与 forge-button.slot 在槽位 " + outputSlot + " 重叠"));
            }
            if (outputSlot >= 0 && outputSlot == backSlot) {
                issues.add(Issue.warn(scope, "output.slot 与 back-button.slot 在槽位 " + outputSlot + " 重叠"));
            }
            if (forgeSlot >= 0 && materialSlotSet.contains(forgeSlot)) {
                issues.add(Issue.warn(scope, "forge-button.slot(" + forgeSlot + ") 与 materials.slots 重叠"));
            }
            if (backSlot >= 0 && materialSlotSet.contains(backSlot)) {
                issues.add(Issue.warn(scope, "back-button.slot(" + backSlot + ") 与 materials.slots 重叠"));
            }
            if (forgeSlot >= 0 && forgeSlot == backSlot) {
                issues.add(Issue.warn(scope, "forge-button.slot 与 back-button.slot 在槽位 " + forgeSlot + " 重叠"));
            }
        }

        return new Report(enabled, disabled, maxPage, issues, refs, currencies);
    }

    private static void probeRuntime(Report report, ItemService items, EconomyService economy) {
        for (ItemRef ref : report.refsToProbe) {
            if (!items.isAvailable(ref)) {
                report.issues.add(Issue.warn("item:" + ref, "物品来源 " + items.providerName(ref) + " 当前不可用"));
                continue;
            }
            ItemStack generated = items.generate(null, ref, 1);
            if (InventoryCompat.isAir(generated)) {
                if ("vanilla".equals(ref.getProvider())) {
                    report.issues.add(Issue.error("item:" + ref, "原版材质无效或为 AIR"));
                } else {
                    report.issues.add(Issue.warn("item:" + ref, "无玩家上下文生成为空，请确认 ID 是否存在或依赖玩家变量"));
                }
            }
        }
        for (String provider : report.economyProviders) {
            if (!economy.isAvailable(provider)) {
                report.issues.add(Issue.warn("economy:" + provider, "经济服务当前不可用"));
            }
        }
    }

    private static void deliverReport(ShitForgePlugin plugin, CommandSender sender, Report report) {
        int errors = report.errorCount();
        int warnings = report.warnCount();

        for (Issue issue : report.issues) {
            String line = "[Check][" + issue.scope + "] " + issue.message;
            if (issue.severity == Severity.ERROR) plugin.getLogger().severe(line);
            else plugin.getLogger().warning(line);
        }

        plugin.getScheduler().runSender(sender, () -> {
            String color = errors > 0 ? "§c" : (warnings > 0 ? "§e" : "§a");
            sender.sendMessage("§8[§6ShitForge§8] " + color + "校验完成§7：启用配方=§f" + report.enabledRecipes
                    + " §7禁用=§f" + report.disabledRecipes
                    + " §7页数=§f" + report.maxPage
                    + " §7错误=§c" + errors
                    + " §7警告=§e" + warnings);

            int shown = Math.min(CHAT_ISSUE_LIMIT, report.issues.size());
            for (int i = 0; i < shown; i++) {
                Issue issue = report.issues.get(i);
                String tag = issue.severity == Severity.ERROR ? "§c[ERROR]" : "§e[WARN]";
                sender.sendMessage("§7- " + tag + " §f" + issue.scope + "§7: " + issue.message);
            }
            if (report.issues.size() > shown) {
                sender.sendMessage("§7... 另有 " + (report.issues.size() - shown) + " 条详情已输出到控制台。");
            }
        });
    }

    private static void checkMainOverlap(List<Issue> issues, Set<Integer> recipeSlots, int slot, String name) {
        if (slot >= 0 && recipeSlots.contains(slot)) {
            issues.add(Issue.warn("gui/main.yml", name + ".slot(" + slot + ") 与 recipe-slots 重叠"));
        }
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
