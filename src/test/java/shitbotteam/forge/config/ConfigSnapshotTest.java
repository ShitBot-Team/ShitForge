package shitbotteam.forge.config;

import shitbotteam.forge.model.ItemRef;
import shitbotteam.forge.model.Recipe;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ConfigSnapshotTest {

    @Test
    public void getRecipeGuiMatchesExactNameAndYmlFallback() {
        YamlConfiguration swordGui = new YamlConfiguration();
        swordGui.set("rows", 4);
        Map<String, YamlConfiguration> guis = new HashMap<>();
        guis.put("sword.yml", swordGui);

        Recipe withExt = new Recipe("s1", true, 1, 0, "", new ItemRef("vanilla", "IRON_SWORD"),
                1, null, null, null, null, null, "sword.yml", "", "");
        Recipe withoutExt = new Recipe("s2", true, 1, 0, "", new ItemRef("vanilla", "IRON_SWORD"),
                1, null, null, null, null, null, "sword", "", "");
        Recipe missing = new Recipe("s3", true, 1, 0, "", new ItemRef("vanilla", "IRON_SWORD"),
                1, null, null, null, null, null, "missing", "", "");

        Map<String, Recipe> recipes = new LinkedHashMap<>();
        recipes.put("s1", withExt);
        recipes.put("s2", withoutExt);
        recipes.put("s3", missing);

        ConfigSnapshot snapshot = new ConfigSnapshot(
                new YamlConfiguration(),
                new YamlConfiguration(),
                new YamlConfiguration(),
                new YamlConfiguration(),
                guis,
                recipes,
                Collections.emptyMap()
        );

        assertSame(swordGui, snapshot.getRecipeGui(withExt));
        assertSame(swordGui, snapshot.getRecipeGui(withoutExt));
        assertEquals(0, snapshot.getRecipeGui(missing).getKeys(false).size());
        assertTrue(snapshot.shouldWarn("warn-once"));
        assertFalse(snapshot.shouldWarn("warn-once"));
        assertSame(snapshot.parseSlots("0-2", 9), snapshot.parseSlots("0-2", 9));
    }

    @Test
    public void messageLinesSupportListsNewlinesAndMissingKeyWithoutHardcodedPrefix() {
        YamlConfiguration messages = new YamlConfiguration();
        messages.set("missing-message", "MISSING:{key}");
        messages.set("banner", Arrays.asList("Line 1 {ver}", "Line 2 {lang}"));
        messages.set("multiline", "A\nB");
        messages.set("empty-list", Collections.<String>emptyList());

        ConfigSnapshot snapshot = new ConfigSnapshot(
                new YamlConfiguration(),
                messages,
                new YamlConfiguration(),
                new YamlConfiguration(),
                Collections.emptyMap(),
                Collections.emptyMap(),
                Collections.emptyMap()
        );

        assertEquals("", snapshot.getPrefix());
        Map<String, String> ph = new LinkedHashMap<>();
        ph.put("ver", "1.0.0");
        ph.put("lang", "en_US");
        assertEquals(Arrays.asList("Line 1 1.0.0", "Line 2 en_US"),
                snapshot.formatMessageLines("banner", ph));
        assertEquals("Line 1 {ver}\nLine 2 {lang}", snapshot.getMessage("banner"));
        assertEquals(Arrays.asList("A", "B"), snapshot.getMessageLines("multiline"));
        assertTrue(snapshot.getMessageLines("empty-list").isEmpty());
        assertEquals(Collections.singletonList("MISSING:no-such-key"),
                snapshot.getMessageLines("no-such-key"));
        assertEquals("no-such-key", snapshot.getMessage("no-such-key"));
    }

    @Test
    public void missingMessageDoesNotRecurseWhenTemplateAbsent() {
        ConfigSnapshot snapshot = new ConfigSnapshot(
                new YamlConfiguration(),
                new YamlConfiguration(),
                new YamlConfiguration(),
                new YamlConfiguration(),
                Collections.emptyMap(),
                Collections.emptyMap(),
                Collections.emptyMap()
        );

        assertEquals(Collections.singletonList("missing-message"),
                snapshot.getMessageLines("missing-message"));
        assertEquals(Collections.singletonList("some-key"),
                snapshot.getMessageLines("some-key"));
    }
}
