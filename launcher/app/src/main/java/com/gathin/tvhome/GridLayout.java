package com.gathin.tvhome;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;

/**
 * grid_layout (config.xml, or a theme's config.json): where the tiles below the dock go, cell by cell.
 *
 * <ul>
 *   <li>a package name: that app's tile in the next cell</li>
 *   <li>{@code ""} or {@code "-"}: an empty cell</li>
 *   <li>{@code "# Title"}: the rest of the row stays empty and the next row starts with Title above it;
 *       {@code "#"} alone breaks the row without a title</li>
 *   <li>{@code "## Text"}: a cell that shows Text instead of an app</li>
 *   <li>{@code "*"}: every app the list does not name, in the grid's usual order</li>
 * </ul>
 *
 * Without a {@code "*"}, the apps the list does not name follow on a row of their own, so a new install still shows.
 */
final class GridLayout {

    /** Builds the cells that are not apps. */
    interface Cells<T> {
        T empty(int index);

        T text(String text, int index);

        String packageOf(T tile);
    }

    static final String REST = "*";

    private GridLayout() {
    }

    static boolean isEmpty(String item) {
        return item.isEmpty() || item.equals("-");
    }

    static boolean isText(String item) {
        return item.startsWith("##");
    }

    static boolean isHeading(String item) {
        return item.startsWith("#") && !isText(item);
    }

    static boolean isPackage(String item) {
        return !isEmpty(item) && !isText(item) && !isHeading(item) && !item.equals(REST);
    }

    /**
     * Where a D-pad step lands in a grid with cells focus cannot take (empty and text cells), or -1 when there is
     * no tile that way. Left/Right stay in the row; Up/Down skip rows without a tile and take the nearest tile in
     * the row they reach, the same column first, then the closer side, left before right.
     *
     * @param position   the focused cell
     * @param rowStep    -1 up, 1 down, 0 for a sideways step
     * @param columnStep -1 towards position 0, 1 away from it, 0 for an up/down step
     * @param columns    cells per row
     * @param count      cells in the grid
     * @param focusable  whether focus can take the cell at a position
     */
    static int step(int position, int rowStep, int columnStep, int columns, int count, IntPredicate focusable) {
        int row = position / columns, column = position % columns;
        if (columnStep != 0) {
            for (int c = column + columnStep; c >= 0 && c < columns; c += columnStep) {
                int p = row * columns + c;
                if (p < count && focusable.test(p)) return p;
            }
            return -1;
        }
        for (int r = row + rowStep; r >= 0 && r * columns < count; r += rowStep) {
            for (int d = 0; d < columns; d++) {
                int left = column - d, right = column + d;
                if (left >= 0 && r * columns + left < count && focusable.test(r * columns + left)) return r * columns + left;
                if (right < columns && r * columns + right < count && focusable.test(r * columns + right)) {
                    return r * columns + right;
                }
            }
        }
        return -1;
    }

    /**
     * Arranges the grid tiles by the layout.
     *
     * @param tiles    the grid's tiles (the dock row left out), in their usual order
     * @param layout   the grid_layout entries, trimmed
     * @param columns  tiles per row
     * @param cells    makes empty and text cells
     * @param headings filled with grid row (0 = the first row below the dock) to title
     * @return the cells in order, the dock row left out
     */
    static <T> List<T> arrange(List<T> tiles, List<String> layout, int columns, Cells<T> cells,
                               Map<Integer, String> headings) {
        Set<String> named = new HashSet<>();
        boolean hasRest = false;
        for (String item : layout) {
            if (isPackage(item)) named.add(item);
            else if (item.equals(REST)) hasRest = true;
        }
        List<T> rest = new ArrayList<>();
        for (T tile : tiles) if (!named.contains(cells.packageOf(tile))) rest.add(tile);

        List<T> out = new ArrayList<>();
        Set<String> placed = new HashSet<>();
        int filler = 0;
        for (String item : layout) {
            if (isHeading(item)) {
                while (out.size() % columns != 0) out.add(cells.empty(filler++));
                String title = item.substring(1).trim();
                if (!title.isEmpty()) headings.put(out.size() / columns, title);
            } else if (isText(item)) {
                out.add(cells.text(item.substring(2).trim(), filler++));
            } else if (isEmpty(item)) {
                out.add(cells.empty(filler++));
            } else if (item.equals(REST)) {
                out.addAll(rest);
                rest.clear();
            } else if (placed.add(item)) {
                for (T tile : tiles) if (item.equals(cells.packageOf(tile))) out.add(tile);
            }
        }
        if (!hasRest && !rest.isEmpty()) {
            while (out.size() % columns != 0) out.add(cells.empty(filler++));
            out.addAll(rest);
        }
        return out;
    }
}
