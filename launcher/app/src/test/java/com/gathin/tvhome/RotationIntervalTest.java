package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class RotationIntervalTest {
    @Test public void secondsWinOverMinutesAndHaveAFloor() {
        assertEquals(10_000L, Config.rotationIntervalMs(10, 30));
        assertEquals(5_000L, Config.rotationIntervalMs(1, 0));
        assertEquals(30 * 60_000L, Config.rotationIntervalMs(0, 30));
        assertEquals(0L, Config.rotationIntervalMs(0, 0));
    }
}
