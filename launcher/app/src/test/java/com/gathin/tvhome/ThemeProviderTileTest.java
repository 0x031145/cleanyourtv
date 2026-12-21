package com.gathin.tvhome;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class ThemeProviderTileTest {
    @Test public void readsThePackageOfATileRequest() {
        assertEquals("com.netflix.ninja", ThemeProvider.tilePackage(Arrays.asList("tile", "com.netflix.ninja.png")));
        assertEquals("flar2.homebutton", ThemeProvider.tilePackage(Arrays.asList("tile", "flar2.homebutton.png")));
    }

    @Test public void refusesAnythingElse() {
        assertNull(ThemeProvider.tilePackage(Collections.singletonList("tile")));
        assertNull(ThemeProvider.tilePackage(Arrays.asList("tiles", "com.a.png")));
        assertNull(ThemeProvider.tilePackage(Arrays.asList("tile", "com.a.jpg")));
        assertNull(ThemeProvider.tilePackage(Arrays.asList("tile", "..png")));
        assertNull(ThemeProvider.tilePackage(Arrays.asList("tile", "nodots.png")));
        assertNull(ThemeProvider.tilePackage(Arrays.asList("tile", "com.a", "b.png")));
        assertNull(ThemeProvider.tilePackage(Arrays.asList("tile", "../config.json.png")));
    }
}
