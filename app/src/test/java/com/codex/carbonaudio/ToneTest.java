package com.codex.carbonaudio;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ToneTest {
    /** Measured on a phone with LibVLC 3.7.0 from a tone at each band, less the preamp. */
    @Test public void agreesWithWhatLibVlcDoes() {
        float[] filters = {6, 6, 4, 4, -1, -1, 2, 2, 3, 3};
        double[] measured = {7.1, 7.2, 5.7, 5.0, .8, -.4, 2.4, 2.9, 3.7, 3.2};
        for (int i = 0; i < Tone.BANDS; i++) assertEquals("band " + i, measured[i], Tone.heard(filters, i), .15);
    }

    @Test public void everyPresetIsHeardAsItsBarsShow() {
        for (String name : Tone.PRESETS) {
            float[] curve = Tone.preset(name), filters = Tone.filters(curve);
            for (int i = 0; i < Tone.BANDS; i++) assertEquals(name + " band " + i, curve[i], Tone.heard(filters, i), .1);
        }
    }

    @Test public void flatSoundPassesUnchanged() {
        float[] filters = Tone.filters(Tone.preset("FLAT"));
        assertArrayEquals(new float[Tone.BANDS], filters, 0f);
        assertEquals(12f, Tone.preamp(filters), 0f);
        assertArrayEquals(new float[Tone.BANDS], Tone.preset("no such name"), 0f);
    }

    @Test public void thereIsRoomForTheStrongestBoost() {
        for (String name : Tone.PRESETS) {
            float[] filters = Tone.filters(Tone.preset(name));
            for (int i = 0; i < Tone.BANDS; i++)
                assertTrue(name, Tone.heard(filters, i) + Tone.preamp(filters) - Tone.UNCHANGED <= 0.001);
        }
    }

    @Test public void extremeCurvesStayInRange() {
        float[] zigzag = new float[Tone.BANDS];
        for (int i = 0; i < Tone.BANDS; i++) zigzag[i] = i % 2 == 0 ? 12 : -12;
        for (float gain : Tone.filters(zigzag)) assertTrue(Math.abs(gain) <= 20);
        float preamp = Tone.preamp(Tone.filters(zigzag));
        assertTrue("" + preamp, preamp > -12 && preamp < 0);
    }

    @Test public void aPresetCannotBeChangedByItsUser() {
        Tone.preset("ROCK")[0] = 9;
        assertEquals(2f, Tone.preset("ROCK")[0], 0f);
    }
}
