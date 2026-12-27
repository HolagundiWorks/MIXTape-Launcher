package com.codex.carbonaudio;

import static org.junit.Assert.*;

import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class SegmentsTest {
    @Test public void everyLetterAndDigitHasItsOwnShape() {
        Set<Integer> shapes = new HashSet<>();
        for (char one : "ABCDEFGHIJKLMNPQRSTUVWXYZ012346789".toCharArray()) {
            assertTrue("" + one, Segments.of(one) != 0);
            assertTrue("" + one, shapes.add(Segments.of(one)));
        }
        assertEquals(Segments.of('O'), Segments.of('0'));            // as on a calculator
        assertEquals(Segments.of('S'), Segments.of('5'));
    }

    @Test public void accentsAndTypographicSignsAreFolded() {
        assertEquals("L'ETE A NIMES", Segments.fold("L’été à Nîmes"));
        assertEquals("ESPANA - ?QUE?", Segments.fold("España – ¿Qué?"));
        assertEquals("COEUR STRASSE", Segments.fold("Cœur Straße"));
    }

    @Test public void otherScriptsAreLeftToAnOrdinaryFont() {
        assertTrue(Segments.fits(Segments.fold("Beyoncé • Halo (Live) ♪")));
        assertFalse(Segments.fits(Segments.fold("아이유")));
        assertFalse(Segments.fits(Segments.fold("ಕನ್ನಡ")));
        assertFalse(Segments.fits(Segments.fold("తెలుగు")));
    }
}
