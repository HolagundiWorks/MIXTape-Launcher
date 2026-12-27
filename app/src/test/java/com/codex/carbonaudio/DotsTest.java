package com.codex.carbonaudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DotsTest {
    private static String picture(char one) {
        StringBuilder all = new StringBuilder();
        for (int row = 0; row < Dots.HIGH; row++) {
            for (int column = 0; column < Dots.WIDE; column++) all.append(Dots.lit(one, column, row) ? '#' : '.');
            all.append('\n');
        }
        return all.toString();
    }

    @Test public void drawsLetters() {
        assertEquals("#####\n..#..\n..#..\n..#..\n..#..\n..#..\n..#..\n", picture('T'));
        assertEquals("#....\n#....\n#....\n#....\n#....\n#....\n#####\n", picture('L'));
    }

    @Test public void hasEverySignOnceAndNoTwoAlike() {
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (char one = ' '; one <= '~'; one++) assertTrue("" + one, seen.add(picture(one)));
    }

    @Test public void foldsAccentsAndKnowsWhatItCannotShow() {
        assertEquals("Cafe \"Ole\" - L'ete...", Dots.fold("Café “Olé” – L’été…"));
        assertTrue(Dots.fits(Dots.fold("Radio Clásica  •  España")));
        assertFalse(Dots.fits(Dots.fold("ಕನ್ನಡ")));
        assertFalse(Dots.fits(Dots.fold("한국")));
    }
}
