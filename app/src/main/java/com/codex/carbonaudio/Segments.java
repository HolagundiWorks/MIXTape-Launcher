package com.codex.carbonaudio;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** The letters of a calculator display, each made of up to fourteen strokes. */
final class Segments {
    /** Start and end of each stroke in a cell of 1 by 1 with its top left at 0,0, in the order of NAMES. */
    static final float[][] STROKES = {
            {0, 0, 1, 0}, {1, 0, 1, .5f}, {1, .5f, 1, 1}, {0, 1, 1, 1}, {0, .5f, 0, 1}, {0, 0, 0, .5f},      // a to f, round the cell
            {0, .5f, .5f, .5f}, {.5f, .5f, 1, .5f},                                                          // g and G, across the middle
            {.07f, .04f, .45f, .45f}, {.5f, 0, .5f, .5f}, {.93f, .04f, .55f, .45f},                            // h, i, j from the middle up
            {.45f, .55f, .07f, .96f}, {.5f, .5f, .5f, 1}, {.55f, .55f, .93f, .96f}};                           // k, l, m from the middle down
    /** Stands for a letter with every stroke. */
    static final char ALL = '\u25A0';
    private static final String NAMES = "abcdefgGhijklm";
    private static final Map<Character, Integer> LETTERS = new HashMap<>();

    static {
        String[] all = {"A abcefgG", "B abcdilG", "C adef", "D abcdil", "E adefgG", "F aefgG", "G acdefG", "H bcefgG", "I adil", "J bcde",
                "K efgjm", "L def", "M bcefhj", "N bcefhm", "O abcdef", "P abefgG", "Q abcdefm", "R abefgGm", "S acdfgG", "T ail", "U bcdef",
                "V efkj", "W bcefkm", "X hjkm", "Y hjl", "Z ajkd",
                "0 abcdef", "1 bc", "2 abdegG", "3 abcdgG", "4 bcfgG", "5 acdfgG", "6 acdefgG", "7 abc", "8 abcdefgG", "9 abcdfgG",
                "- gG", "+ gGil", "/ jk", "\\ hm", "* gGhijklm", "' i", "\" fi", "( jm", ") hk", "[ adef", "] abcd", "< jm", "> hk", "_ d", "= dgG",
                "| il", "! bc", "? abGl", "& adeghim", "% cfjk", "$ acdfgGil", "@ abdeGi", "# bcdgGil"};
        for (String one : all) {
            int strokes = 0;
            for (char name : one.substring(2).toCharArray()) strokes |= 1 << NAMES.indexOf(name);
            LETTERS.put(one.charAt(0), strokes);
        }
    }

    private Segments() {}

    /** The text in the capitals that the display has, without accents. */
    static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toUpperCase(Locale.ROOT)
                .replace("Œ", "OE").replace("Æ", "AE").replace('Ø', 'O').replace('Ł', 'L').replace('¿', '?').replace('¡', '!')
                .replaceAll("[’‘´`]", "'").replaceAll("[“”«»]", "\"").replaceAll("[–—−]", "-").replace("…", "...");
    }

    /** Whether every letter of a folded text can be shown; Korean or Telugu script, for example, cannot. */
    static boolean fits(String folded) {
        for (char one : folded.toCharArray()) if (Character.isLetterOrDigit(one) && !LETTERS.containsKey(one)) return false;
        return true;
    }

    /** The strokes of a letter, one bit for each of STROKES; 0 for a space, a dot or a sign that the display does not have. */
    static int of(char one) {
        if (one == ALL) return (1 << STROKES.length) - 1;
        Integer strokes = LETTERS.get(one);
        return strokes == null ? 0 : strokes;
    }
}
