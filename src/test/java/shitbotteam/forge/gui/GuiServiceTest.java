package shitbotteam.forge.gui;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;
import shitbotteam.forge.config.MergedConfig;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class GuiServiceTest {

    @Test
    public void readLegacyDataHandlesMissingDataAndDurabilityOnYaml() {
        YamlConfiguration gui = new YamlConfiguration();
        String path = "custom-items.border";

        assertNull(GuiService.readLegacyData(gui, path));

        gui.set(path + ".durability", 7);
        assertEquals(Integer.valueOf(7), GuiService.readLegacyData(gui, path));

        gui.set(path + ".data", 15);
        assertEquals(Integer.valueOf(15), GuiService.readLegacyData(gui, path));
    }

    @Test
    public void readLegacyDataHandlesMissingDataAndDurabilityOnMergedConfig() {
        YamlConfiguration base = new YamlConfiguration();
        YamlConfiguration override = new YamlConfiguration();
        MergedConfig merged = new MergedConfig(base, override);
        String path = "custom-items.border";

        assertNull(GuiService.readLegacyData(merged, path));

        base.set(path + ".durability", 3);
        assertEquals(Integer.valueOf(3), GuiService.readLegacyData(merged, path));

        override.set(path + ".data", 14);
        assertEquals(Integer.valueOf(14), GuiService.readLegacyData(merged, path));
    }
}
