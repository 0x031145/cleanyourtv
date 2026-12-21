package com.gathin.tvhome;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
