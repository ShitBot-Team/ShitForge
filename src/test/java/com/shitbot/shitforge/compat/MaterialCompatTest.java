package com.shitbot.shitforge.compat;

import org.bukkit.Material;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class MaterialCompatTest {

    @Test
    public void resolvesLegacyAndFlattenedMaterialsOnLegacyBaseline() {
        // Test runtime uses spigot-api 1.8.8 without a server (VersionUtil defaults to 1.8.8).
        MaterialCompat.ResolvedMaterial grayPane = MaterialCompat.resolve("GRAY_STAINED_GLASS_PANE");
        assertTrue(grayPane.isValid());
        assertEquals(Material.getMaterial("STAINED_GLASS_PANE"), grayPane.getMaterial());
        assertEquals(Short.valueOf((short) 7), grayPane.getLegacyData());

        MaterialCompat.ResolvedMaterial blackPane = MaterialCompat.resolve("BLACK_STAINED_GLASS_PANE");
        assertTrue(blackPane.isValid());
        assertEquals(Material.getMaterial("STAINED_GLASS_PANE"), blackPane.getMaterial());
        assertEquals(Short.valueOf((short) 15), blackPane.getLegacyData());

        MaterialCompat.ResolvedMaterial legacyPane = MaterialCompat.resolve("STAINED_GLASS_PANE:11");
        assertTrue(legacyPane.isValid());
        assertEquals(Material.getMaterial("STAINED_GLASS_PANE"), legacyPane.getMaterial());
        assertEquals(Short.valueOf((short) 11), legacyPane.getLegacyData());

        MaterialCompat.ResolvedMaterial table = MaterialCompat.resolve("CRAFTING_TABLE");
        assertTrue(table.isValid());
        assertEquals(Material.getMaterial("WORKBENCH"), table.getMaterial());
        assertNull(table.getLegacyData());

        MaterialCompat.ResolvedMaterial head = MaterialCompat.resolve("PLAYER_HEAD");
        assertTrue(head.isValid());
        assertEquals(Material.getMaterial("SKULL_ITEM"), head.getMaterial());
        assertEquals(Short.valueOf((short) 3), head.getLegacyData());

        MaterialCompat.ResolvedMaterial paper = MaterialCompat.resolve("PAPER");
        assertTrue(paper.isValid());
        assertEquals(Material.PAPER, paper.getMaterial());
        assertNull(paper.getLegacyData());
    }

    @Test
    public void invalidAndEmptyNamesReturnEmpty() {
        assertFalse(MaterialCompat.resolve("").isValid());
        assertFalse(MaterialCompat.resolve("   ").isValid());
        assertFalse(MaterialCompat.resolve("NOT_A_REAL_MATERIAL_XYZ").isValid());
        assertNotNull(MaterialCompat.unavailableMaterial());
    }

    @Test
    public void withLegacyDataAppendsOnlyWhenSuffixMissing() {
        assertEquals("STAINED_GLASS_PANE:7", MaterialCompat.withLegacyData("STAINED_GLASS_PANE", 7));
        assertEquals("STAINED_GLASS_PANE:15", MaterialCompat.withLegacyData("STAINED_GLASS_PANE:15", 7));
        assertEquals("WOOL:0", MaterialCompat.withLegacyData("WOOL", -1));
        assertEquals("WOOL:" + Short.MAX_VALUE, MaterialCompat.withLegacyData("WOOL", 99999));
    }
}
