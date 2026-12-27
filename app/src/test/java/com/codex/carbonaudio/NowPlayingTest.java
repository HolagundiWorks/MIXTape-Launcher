package com.codex.carbonaudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

/** The texts are ones that the listed stations sent on 27 December 2026, or of the same form. */
public class NowPlayingTest {
    private static void song(String text, String artist, String title) {
        NowPlaying now = NowPlaying.parse(text, "Some Station", false);
        assertEquals(text, title, now.title);
        assertEquals(text, artist, now.artist);
        assertEquals(text, "", now.programme);
    }

    private static void programme(String text, String station, String shown) {
        NowPlaying now = NowPlaying.parse(text, station, false);
        assertFalse(text, now.isSong());
        assertEquals(text, shown, now.programme);
    }

    @Test public void artistAndTitle() {
        song("The Smiths - How Soon Is Now?", "The Smiths", "How Soon Is Now?");
        song("Lee Dorsey - Who's Gonna' Help Brother Get Further (1970)", "Lee Dorsey", "Who's Gonna' Help Brother Get Further (1970)");
        song("KUMAR SANU - AISI HALAT KISI KI - TADIPAAR", "KUMAR SANU", "Aisi Halat Kisi Ki - Tadipaar");
        song("Jay-Z - 99 Problems", "Jay-Z", "99 Problems");
        song("BSS &amp; Lee Young Ji -  Fighting ", "BSS & Lee Young Ji", "Fighting");
    }

    @Test public void someStationsPutTheTitleFirst() {
        NowPlaying now = NowPlaying.parse("Belsunce Breakdown - Bouga", "Generations Rap FR Gold", true);
        assertEquals("Bouga", now.artist);
        assertEquals("Belsunce Breakdown", now.title);
    }

    @Test public void titlesAreInTitleCase() {
        assertEquals("Sauver L'Amour", NowPlaying.titleCase("SAUVER L'AMOUR"));
        assertEquals("Cómo Hablar", NowPlaying.titleCase("Cómo hablar"));
        assertEquals("Don't Stop (I'm Here)", NowPlaying.titleCase("DON'T STOP (I'M HERE)"));
        assertEquals("L'Été", NowPlaying.titleCase("l'été"));
        assertEquals("Bet You Wanna (Feat. Cardi B)", NowPlaying.titleCase("Bet You Wanna (feat. Cardi B)"));
        assertEquals("NYC To McDonald's", NowPlaying.titleCase("NYC to McDonald's"));
        assertEquals("1979", NowPlaying.titleCase("1979"));
        assertEquals("푸르던", NowPlaying.titleCase("푸르던"));
    }

    @Test public void otherScripts() {
        song("잔나비 - 조이풀 조이풀", "잔나비", "조이풀 조이풀");
        song("Sergio Dalma - El jardín prohibido", "Sergio Dalma", "El Jardín Prohibido");
        song("ಪಿ. ಬಿ. ಶ್ರೀನಿವಾಸ್ - ಆಡಿಸಿ ನೋಡು", "ಪಿ. ಬಿ. ಶ್ರೀನಿವಾಸ್", "ಆಡಿಸಿ ನೋಡು");
        song("लता मंगेशकर - लग जा गले", "लता मंगेशकर", "लग जा गले");
    }

    @Test public void aStationThatNamesItselfIsNotASong() {
        programme("90s90s - TRANCE", "90s90s Trance", "");
        programme("RADIO BOB - Nu Metal", "RADIO BOB! Nu Metal", "");
        programme("*** BR Klassik - Die ganze Welt der Klassischen Musik", "BR-Klassik", "Die ganze Welt der Klassischen Musik");
    }

    @Test public void quotedTitleComesFirst() {
        song("\"Suite Bergamasque: Clair de lune (Moonlight)\" - Claude Debussy -", "Claude Debussy", "Suite Bergamasque: Clair De Lune (Moonlight)");
        song("\"Piano Concerto No. 21 \"Elvira Madigan\": Andante\" - Wolfgang Amadeus Mozart - Scottish Chamber Orchestra",
                "Wolfgang Amadeus Mozart - Scottish Chamber Orchestra", "Piano Concerto No. 21 \"Elvira Madigan\": Andante");
    }

    @Test public void theStationsOwnNumberIsCutOff() {
        song("Mauvais Djo - 4 §7830553", "Mauvais Djo", "4");
    }

    @Test public void songsNamedWithNumbersStaySongs() {
        song("The Smashing Pumpkins - 1979", "The Smashing Pumpkins", "1979");
        song("100% - One Day", "100%", "One Day");
    }

    @Test public void unknownOrNumberedArtistIsLeftOut() {
        song("Unknown - Oriyan 19", "", "Oriyan 19");
        song("7504 - Clímax", "", "Clímax");
    }

    @Test public void internalNumbersAreNotSongs() {
        programme("5782 - 5782", "NRJ", "");
        programme("nrjaudio_860586 - nrjaudio_860586", "NRJ", "");
        programme("2026-12-27-1200-hi-v2", "News Radio Hindi", "");
    }

    @Test public void programmeNames() {
        programme("LE GRAND MATIN WEEK-END avec Laurence Peraud", "Sud Radio", "LE GRAND MATIN WEEK-END avec Laurence Peraud");
        programme("SKYROCK - 100% Français", "Skyrock", "100% Français");
        programme("FM4 Morning Show | fm4.orf.at", "FM4", "FM4 Morning Show | fm4.orf.at");
    }

    @Test public void theStationNameAndAddressesAddNothing() {
        programme("Skyrock", "Skyrock", "");
        programme("Radio Swiss Classic - www.radioswissclassic.ch", "Radio Swiss Classic", "");
        programme("Tracklist: https://dancewave.online/", "Dance Wave", "");
    }

    @Test public void nothingSent() {
        programme(null, "FIP", "");
        programme("", "FIP", "");
        programme(" - ", "FIP", "");
        programme(" \u0000 ", "FIP", "");
    }
}
