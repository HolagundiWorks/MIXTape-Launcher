package com.codex.carbonaudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

public class FlagsTest {
    private static String picture(String country) {
        StringBuilder all = new StringBuilder();
        for (int y = 0; y < Flags.SIZE; y++) for (int x = 0; x < Flags.SIZE; x++) if (Flags.inside(x, y)) all.append(Flags.dot(country, x, y)).append(' ');
        return all.toString();
    }

    @Test public void everyCountryOfTheStationsHasAFlagOfItsOwn() throws Exception {
        Map<String, String> seen = new HashMap<>();
        try (InputStreamReader in = new InputStreamReader(new FileInputStream("src/main/assets/stations.txt"), "UTF-8")) {
            for (Station one : Station.read(in)) {
                assertTrue(one.place, Flags.has(one.place) || one.place.equals("Online"));
                String other = seen.put(picture(one.place), one.place);
                assertTrue(one.place + " looks like " + other, other == null || other.equals(one.place));
            }
        }
    }

    @Test public void stripesAreInOrder() {
        assertEquals(0xFFFF9933, Flags.dot("India", 8, 1));
        assertEquals(0xFF138808, Flags.dot("India", 8, 15));
        assertEquals(0xFF1F55B5, Flags.dot("France", 1, 8));
        assertEquals(0xFFEF4135, Flags.dot("France", 15, 8));
    }

    @Test public void aStationWithoutACountryHasAGlobe() {
        assertFalse(Flags.has("Online"));
        assertEquals(0, Flags.dot("Online", 0, 0));
        assertTrue(Flags.dot("Online", 8, 8) != 0);
    }
}
