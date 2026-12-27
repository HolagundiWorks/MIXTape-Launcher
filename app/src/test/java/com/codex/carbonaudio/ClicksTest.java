package com.codex.carbonaudio;

import static org.junit.Assert.*;

import org.junit.Test;

public class ClicksTest {
    private static final int SILVER = 0, BLACK = 1, MODERN = 2;

    @Test public void everySoundIsShortHeardAndSilentAtItsEnds() {
        for (int skin = SILVER; skin <= MODERN; skin++) for (int kind : new int[]{Clicks.DOWN, Clicks.UP, Clicks.TICK}) {
            short[] wave = Clicks.wave(skin, kind);
            int loudest = 0;
            for (short one : wave) loudest = Math.max(loudest, Math.abs(one));
            assertTrue(wave.length <= Clicks.RATE / 10);
            assertTrue("skin " + skin + " kind " + kind + ": " + loudest, loudest > 3000 && loudest < 32767);
            assertEquals(0, wave[0]);
            assertEquals(0, wave[wave.length - 1]);
        }
    }

    @Test public void aKeyGoingDownIsTheLoudest() {
        for (int skin = SILVER; skin <= MODERN; skin++) {
            assertTrue(energy(skin, Clicks.DOWN) > energy(skin, Clicks.UP));
            assertTrue(energy(skin, Clicks.UP) > energy(skin, Clicks.TICK));
        }
    }

    @Test public void rubberIsDullerThanMetal() {
        for (int kind : new int[]{Clicks.DOWN, Clicks.UP, Clicks.TICK}) assertTrue("kind " + kind, brightness(BLACK, kind) * 2 < brightness(SILVER, kind));
    }

    private static double energy(int skin, int kind) {
        double sum = 0;
        for (short one : Clicks.wave(skin, kind)) sum += (double) one * one;
        return sum;
    }

    /** How fast the sound moves for its strength; the higher, the brighter it sounds. */
    private static double brightness(int skin, int kind) {
        short[] wave = Clicks.wave(skin, kind);
        double moves = 0;
        for (int i = 1; i < wave.length; i++) moves += Math.pow(wave[i] - wave[i - 1], 2);
        return Math.sqrt(moves / energy(skin, kind));
    }
}
