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

    /** 4 columns: row 0 is a full dock, row 1 "a _ b _", row 2 a text-only row, row 3 "_ _ _ c". */
    private static final boolean[] CELLS_FOCUSABLE = {
            true, true, true, true,
            true, false, true, false,
            false, false, false, false,
            false, false, false, true,
    };

    private static int step(int position, int rowStep, int columnStep) {
        return GridLayout.step(position, rowStep, columnStep, 4, CELLS_FOCUSABLE.length, p -> CELLS_FOCUSABLE[p]);
    }

    @Test public void sidewaysStepsSkipGapsAndStopAtTheRowEnd() {
        assertEquals(6, step(4, 0, 1));
        assertEquals(-1, step(6, 0, 1));
        assertEquals(4, step(6, 0, -1));
        assertEquals(-1, step(4, 0, -1));
    }

    @Test public void upAndDownTakeTheNearestTileAndSkipRowsWithout() {
        assertEquals(4, step(0, 1, 0));
        assertEquals(4, step(1, 1, 0));      // same distance both ways: the left one
        assertEquals(6, step(3, 1, 0));
        assertEquals(15, step(6, 1, 0));     // the text-only row is skipped
        assertEquals(-1, step(15, 1, 0));
        assertEquals(6, step(15, -1, 0));
        assertEquals(3, step(7, -1, 0));
    }

    @Test public void aShortLastRowIsNotReadPastTheEnd() {
        boolean[] cells = {true, true, true, true, true};
        assertEquals(4, GridLayout.step(3, 1, 0, 4, cells.length, p -> cells[p]));
        assertEquals(-1, GridLayout.step(4, 0, 1, 4, cells.length, p -> cells[p]));
    }

    @Test public void aBareHashOnlyBreaksTheRowAndNotAtARowStart() {
        Map<Integer, String> headings = new HashMap<>();
        List<String> out = arrange(Arrays.asList("a", "b"), headings, "#", "a", "#", "b");
        assertEquals(Arrays.asList("a", "_", "_", "_", "b"), out);
        assertTrue(headings.isEmpty());
    }
}
