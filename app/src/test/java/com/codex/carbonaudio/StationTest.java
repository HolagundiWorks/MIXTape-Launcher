package com.codex.carbonaudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.net.URI;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class StationTest {
    /** Gradle runs unit tests in the folder of the module. */
    private static List<Station> listed() throws IOException {
        try (InputStreamReader in = new InputStreamReader(new FileInputStream("src/main/assets/stations.txt"), "UTF-8")) {
            return Station.read(in);
        }
    }

    @Test public void everyGroupHasStations() throws IOException {
        List<Station> all = listed();
        for (String group : Station.GROUPS) assertTrue(group, Station.inGroup(all, group).size() >= 10);
        for (Station one : all) assertTrue(one.group, Arrays.asList(Station.GROUPS).contains(one.group));
        int language = 0;                                            // the list scrolls through them in this order
        for (Station one : all) {
            int at = Arrays.asList(Station.GROUPS).indexOf(one.group);
            assertTrue(one.name, at >= language);
            language = at;
        }
    }

    @Test public void addressesAreHttpsWithoutTokensAndListedOnce() throws IOException {
        Set<String> urls = new HashSet<>(), names = new HashSet<>();
        for (Station one : listed()) {
            assertEquals(one.name, "https", URI.create(one.url).getScheme());
            assertTrue(one.name, !one.url.matches("(?i).*(token|policy|signature|expires)=.*"));
            assertTrue(one.name, urls.add(one.url));
            assertTrue(one.name, names.add(one.name));
            assertTrue(one.font, new File("src/main/assets/fonts/" + one.font + ".ttf").isFile());
            assertTrue(one.name, !one.name.isEmpty() && !one.place.isEmpty());
        }
    }

    @Test public void readsLinesAndSkipsNotes() throws IOException {
        List<Station> all = Station.read(new StringReader("# note\n\n Hindi | A | India | songs | #BB1919 anton | https://a/x?b=1|2 \nHindi|B|India|programme|clear #00A7A0 allura|https://b\n"));
        assertEquals(2, all.size());
        assertEquals("A", all.get(0).name);
        assertEquals("https://a/x?b=1|2", all.get(0).url);
        assertTrue(all.get(0).songs);
        assertTrue(!all.get(1).songs);
        assertEquals(0xFFBB1919, all.get(0).colour);
        assertEquals(0xFF00A7A0, all.get(1).colour);
        assertTrue(!all.get(0).clear && all.get(1).clear);
        assertEquals("anton", all.get(0).font);
        assertEquals("allura", all.get(1).font);
        Station reversed = Station.read(new StringReader("French | C | France | songs title first | #000000 anton | https://c")).get(0);
        assertTrue(reversed.songs && reversed.titleFirst && !all.get(0).titleFirst);
    }

    @Test(expected = IOException.class) public void refusesAnIncompleteLine() throws IOException {
        Station.read(new StringReader("Hindi | A | https://a"));
    }

    @Test public void nextAndPreviousGoRoundTheGroup() {
        Station a = station("Hindi"), b = station("Hindi"), other = station("French");
        List<Station> all = Arrays.asList(a, other, b);
        assertSame(b, Station.beside(all, a, 1));
        assertSame(a, Station.beside(all, b, 1));
        assertSame(b, Station.beside(all, a, -1));
        assertSame(other, Station.beside(all, other, 1));
        assertSame(a, Station.beside(all, null, 1));
        assertNull(Station.beside(Collections.<Station>emptyList(), null, 1));
    }

    private static Station station(String group) { return new Station(group, "x", "y", "programme", "#000000 anton", "https://z"); }
}
