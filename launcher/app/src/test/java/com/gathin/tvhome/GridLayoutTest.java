package com.gathin.tvhome;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class GridLayoutTest {
    /** Tiles are package names; an empty cell is "_" and a text cell "=Text". */
    private static final GridLayout.Cells<String> CELLS = new GridLayout.Cells<String>() {
        @Override public String empty(int index) {
            return "_";
        }

        @Override public String text(String text, int index) {
            return "=" + text;
        }

        @Override public String packageOf(String tile) {
            return tile;
        }
    };

    private static List<String> arrange(List<String> tiles, Map<Integer, String> headings, String... layout) {
        return GridLayout.arrange(tiles, Arrays.asList(layout), 4, CELLS, headings);
    }

    @Test public void headingsStartRowsAndGapsKeepTheirCells() {
        Map<Integer, String> headings = new HashMap<>();
        List<String> out = arrange(Arrays.asList("a", "b", "c", "d", "e"), headings,
                "# Video", "a", "", "b", "# Games", "c", "## Soon", "-", "d", "*");
        assertEquals(Arrays.asList("a", "_", "b", "_", "c", "=Soon", "_", "d", "e"), out);
        assertEquals("Video", headings.get(0));
        assertEquals("Games", headings.get(1));
        assertEquals(2, headings.size());
    }

    @Test public void unnamedAppsFollowOnTheirOwnRowWithoutAStar() {
        Map<Integer, String> headings = new HashMap<>();
        List<String> out = arrange(Arrays.asList("x", "a", "y"), headings, "a");
        assertEquals(Arrays.asList("a", "_", "_", "_", "x", "y"), out);
        assertTrue(headings.isEmpty());
    }

    @Test public void aStarPlacesTheRestThereKeepingTheirOrder() {
        List<String> out = arrange(Arrays.asList("x", "a", "y"), new HashMap<>(), "*", "#", "a");
        assertEquals(Arrays.asList("x", "y", "_", "_", "a"), out);
    }

    @Test public void missingAppsAndRepeatsTakeNoCell() {
        List<String> out = arrange(Arrays.asList("a", "b"), new HashMap<>(), "gone", "a", "a", "b");
        assertEquals(Arrays.asList("a", "b"), out);
    }

    @Test public void aBareHashOnlyBreaksTheRowAndNotAtARowStart() {
        Map<Integer, String> headings = new HashMap<>();
        List<String> out = arrange(Arrays.asList("a", "b"), headings, "#", "a", "#", "b");
        assertEquals(Arrays.asList("a", "_", "_", "_", "b"), out);
        assertTrue(headings.isEmpty());
    }
}
