package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class IdleWallpaperTest {
    @Test public void offStaysOffAndShortTimesHaveAFloor() {
        assertEquals(0L, Config.idleWallpaperMs(0));
        assertEquals(5_000L, Config.idleWallpaperMs(2));
        assertEquals(60_000L, Config.idleWallpaperMs(60));
    }
}
