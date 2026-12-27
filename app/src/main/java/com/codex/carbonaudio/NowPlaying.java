package com.codex.carbonaudio;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a stream says it is playing. Stations put songs, programme names, web addresses and internal numbers
 * in the same field, so only "artist - title" counts as a song; nothing is guessed.
 */
final class NowPlaying {
    static final NowPlaying NOTHING = new NowPlaying("", "", "");

    /** The song, or empty when the stream names none. */
    final String title, artist;
    /** Other text worth showing, such as the name of a programme; empty with a song. */
    final String programme;

    private static final Pattern QUOTED = Pattern.compile("^\"(.+?)\"\\s+-\\s+(.+?)[\\s-]*$");
    private static final Pattern ADDRESS = Pattern.compile("(?i)https?://|\\bwww\\.");

    private NowPlaying(String title, String artist, String programme) {
        this.title = title;
        this.artist = artist;
        this.programme = programme;
    }

    boolean isSong() { return !title.isEmpty(); }

    static NowPlaying parse(String text, String stationName, boolean titleFirst) {
        String all = clean(text);
        if (all.isEmpty() || ADDRESS.matcher(all).find()) return NOTHING;
        String artist, title;
        Matcher quoted = QUOTED.matcher(all);
        if (quoted.matches()) {                       // YourClassical: "Title" - Composer -
            title = quoted.group(1).trim();
            artist = quoted.group(2).trim();
        } else {
            int dash = all.indexOf(" - ");
            if (dash < 0) return programme(all, stationName);
            artist = all.substring(0, dash).trim();
            title = all.substring(dash + 3).replaceAll("^[\\s-]+|\\s+-*$", "");
            if (titleFirst) { String first = artist; artist = title; title = first; }
        }
        if (isCode(artist) && isCode(title)) return NOTHING; // NRJ: 5782 - 5782
        if (title.isEmpty() || artist.equalsIgnoreCase(title)) return programme(artist, stationName);
        if (sameName(artist + title, stationName)) return NOTHING;     // "90s90s - TRANCE" of 90s90s Trance
        if (sameName(artist, stationName)) return programme(title, stationName);
        if (sameName(title, stationName)) return programme(artist, stationName);
        if (isCode(artist) || artist.equalsIgnoreCase("unknown") || artist.equalsIgnoreCase("unknown artist")) artist = "";
        return new NowPlaying(titleCase(title), artist, "");
    }

    private static NowPlaying programme(String text, String stationName) {
        return letters(text).isEmpty() || isCode(text) || sameName(text, stationName) ? NOTHING : new NowPlaying("", "", text);
    }

    /** "SAUVER L'AMOUR" as "Sauver L'Amour". Capitals inside a title that is not all capitals stay, as in "FM4 at McDonald's". */
    static String titleCase(String title) {
        String text = title.equals(title.toUpperCase(Locale.ROOT)) ? title.toLowerCase(Locale.ROOT) : title;
        StringBuilder out = new StringBuilder(text);
        for (int i = 0; i < text.length(); i++) {
            char before = i == 0 ? ' ' : text.charAt(i - 1);
            boolean starts = !Character.isLetterOrDigit(before) && Character.getType(before) != Character.NON_SPACING_MARK;
            if (starts && (before == '\'' || before == '\u2019'))        // L'Amour, but Don't
                starts = i < 2 || !Character.isLetter(text.charAt(i - 2))
                        || (i == 2 || !Character.isLetter(text.charAt(i - 3))) && text.substring(i).matches("\\p{L}{3}.*");
            if (starts) out.setCharAt(i, Character.toTitleCase(text.charAt(i)));
        }
        return out.toString();
    }

    private static String clean(String text) {
        if (text == null) return "";
        return text.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
                .replaceAll("[\\p{Cntrl}\\s]+", " ").trim()
                .replaceAll(" ?\u00a7\\d+$", "");      // Skyrock ends titles with a number of its own
    }

    /** A number or file name of the station's own system: one word with a run of digits in it. */
    private static boolean isCode(String text) {
        return text.matches("\\d{4,}|(?=\\S*\\d{4})\\S*[_-]\\S*");
    }

    private static boolean sameName(String text, String stationName) {
        return letters(text).equals(letters(stationName));
    }

    private static String letters(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]", "");
    }
}
