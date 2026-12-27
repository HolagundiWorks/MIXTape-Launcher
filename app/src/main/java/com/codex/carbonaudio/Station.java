package com.codex.carbonaudio;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One radio station of assets/stations.txt, and the choice of the one before or after it. */
final class Station {
    static final String[] GROUPS = {"International", "Hindi", "Spanish", "French", "Korean", "Kannada", "Telugu",
            "Trance", "Hip-Hop", "Classic Rock", "Metal", "Classical", "Jazz"};

    final String group, name, place, url;
    /** Whether the stream was seen to name its songs. */
    final boolean songs;
    /** Whether it puts the title before the artist, unlike the others. */
    final boolean titleFirst;
    /** The colour of the card on its cassette, and whether the cassette is transparent. */
    final int colour;
    final boolean clear;
    /** The font of assets/fonts that its cassette is written in. */
    final String font;

    Station(String group, String name, String place, String sends, String look, String url) {
        this.group = group;
        this.name = name;
        this.place = place;
        this.songs = sends.startsWith("songs");
        this.titleFirst = sends.equals("songs title first");
        String[] looks = look.split("\\s+");                     // [clear] #RRGGBB font
        this.clear = looks[0].equals("clear");
        this.colour = 0xFF000000 | Integer.parseInt(looks[looks.length - 2].substring(1), 16);
        this.font = looks[looks.length - 1];
        this.url = url;
    }

    /** Reads "group | name | place | what it sends | colour and font | address" lines; empty lines and # lines are skipped. */
    static List<Station> read(Reader source) throws IOException {
        List<Station> stations = new ArrayList<>();
        BufferedReader lines = new BufferedReader(source);
        for (String line; (line = lines.readLine()) != null; ) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] part = line.split("\\s*\\|\\s*", 6);
            if (part.length < 6) throw new IOException("Not a station: " + line);
            stations.add(new Station(part[0], part[1], part[2], part[3], part[4], part[5]));
        }
        return Collections.unmodifiableList(stations);
    }

    static List<Station> inGroup(List<Station> all, String group) {
        List<Station> found = new ArrayList<>();
        for (Station station : all) if (station.group.equals(group)) found.add(station);
        return found;
    }

    /** The station before (-1) or after (1) the current one, round its own group. */
    static Station beside(List<Station> all, Station current, int direction) {
        if (all.isEmpty()) return null;
        if (current == null) return all.get(0);
        List<Station> group = inGroup(all, current.group);
        if (group.isEmpty()) return all.get(0);
        int at = group.indexOf(current);
        return group.get((at + direction + group.size()) % group.size());
    }
}
