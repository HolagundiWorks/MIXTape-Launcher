package com.codex.carbonaudio;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class IcyInputStreamTest {
    private final List<String> titles = new ArrayList<>();

    /** A stream with "interval" bytes of sound before each text; every byte of sound is 0xFF, 0, 1, 2 and so on. */
    private static byte[] stream(int interval, byte[]... texts) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] text : texts) {
            out.write(sound(interval));
            int size = (text.length + 15) / 16;
            out.write(size);
            out.write(Arrays.copyOf(text, size * 16));
        }
        return out.toByteArray();
    }

    private static byte[] sound(int length) {
        byte[] sound = new byte[length];
        for (int i = 0; i < length; i++) sound[i] = (byte) (i - 1);
        return sound;
    }

    private byte[] heard(InputStream in, int interval, int step) throws IOException {
        IcyInputStream icy = new IcyInputStream(in, interval, titles::add);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] part = new byte[step];
        for (int count; (count = icy.read(part)) >= 0; ) out.write(part, 0, count);
        return out.toByteArray();
    }

    @Test public void takesTheTextsOutOfTheSound() throws IOException {
        byte[] all = stream(100, "StreamTitle='A - B';StreamUrl='';".getBytes("UTF-8"), new byte[0], "StreamTitle='C - D';".getBytes("UTF-8"));
        ByteArrayOutputStream sound = new ByteArrayOutputStream();
        for (int i = 0; i < 3; i++) sound.write(sound(100));
        for (int step : new int[]{1, 7, 100, 4096}) {
            titles.clear();
            assertArrayEquals(sound.toByteArray(), heard(new ByteArrayInputStream(all), 100, step));
            assertEquals(Arrays.asList("A - B", "C - D"), titles);
        }
    }

    @Test public void readsATextThatArrivesInPieces() throws IOException {
        byte[] all = stream(10, "StreamTitle='잔나비 - 조이풀 조이풀';".getBytes("UTF-8"));
        InputStream slow = new ByteArrayInputStream(all) {
            @Override public synchronized int read(byte[] into, int from, int length) { return super.read(into, from, Math.min(length, 3)); }
        };
        assertArrayEquals(sound(10), heard(slow, 10, 64));
        assertEquals(Arrays.asList("잔나비 - 조이풀 조이풀"), titles);
    }

    @Test public void aStreamWithoutTextsIsLeftAsItIs() throws IOException {
        assertArrayEquals(sound(300), heard(new ByteArrayInputStream(sound(300)), 0, 64));
        assertTrue(titles.isEmpty());
    }

    @Test(expected = EOFException.class) public void noticesAnEndInsideAText() throws IOException {
        heard(new ByteArrayInputStream(Arrays.copyOf(stream(10, "StreamTitle='A - B';".getBytes("UTF-8")), 20)), 10, 64);
    }

    @Test public void findsTheTitle() {
        assertEquals("Lee Dorsey - Who's Gonna' Help Brother", IcyInputStream.title("StreamTitle='Lee Dorsey - Who's Gonna' Help Brother';StreamUrl='x';"));
        assertEquals("", IcyInputStream.title("StreamTitle='';StreamUrl='';adw_ad='true';"));
        assertEquals("A - B", IcyInputStream.title("StreamTitle='A - B'"));
        assertNull(IcyInputStream.title("StreamUrl='';"));
    }

    @Test public void readsTheOlderCodeToo() throws IOException {
        assertEquals("El jardín", IcyInputStream.decode("El jardín".getBytes("windows-1252")));
        assertEquals("El jardín", IcyInputStream.decode("El jardín\0\0\0".getBytes("UTF-8")));
    }
}
