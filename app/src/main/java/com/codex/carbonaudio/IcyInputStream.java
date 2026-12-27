package com.codex.carbonaudio;

import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;

/**
 * The sound of an ICY (Shoutcast or Icecast) stream without the texts between it. After every "interval" bytes of sound
 * comes one byte with the length of a text in 16s, then the text, such as StreamTitle='Artist - Song';StreamUrl='';
 */
final class IcyInputStream extends FilterInputStream {
    interface Listener { void onTitle(String title); }

    private final int interval;
    private final Listener listener;
    private int untilText;

    /** An interval of 0 stands for a stream without texts. */
    IcyInputStream(InputStream in, int interval, Listener listener) {
        super(in);
        this.interval = interval;
        this.listener = listener;
        untilText = interval;
    }

    @Override public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
    }

    @Override public int read(byte[] into, int from, int length) throws IOException {
        if (interval <= 0 || length == 0) return in.read(into, from, length);
        if (untilText == 0) {
            int size = in.read();
            if (size < 0) return -1;
            if (size > 0) readText(size * 16);
            untilText = interval;
        }
        int count = in.read(into, from, Math.min(length, untilText));
        if (count > 0) untilText -= count;
        return count;
    }

    private void readText(int size) throws IOException {
        byte[] text = new byte[size];
        for (int at = 0; at < size; ) {
            int count = in.read(text, at, size - at);
            if (count < 0) throw new EOFException("The stream ended inside a text");
            at += count;
        }
        String title = title(decode(text));
        if (title != null) listener.onTitle(title);
    }

    /** The value of StreamTitle, which may hold quotes itself; null if the text has none. */
    static String title(String text) {
        int from = text.indexOf("StreamTitle='");
        if (from < 0) return null;
        from += "StreamTitle='".length();
        int to = text.indexOf("';", from);
        if (to < 0) to = text.lastIndexOf('\'');
        return to < from ? text.substring(from) : text.substring(from, to);
    }

    /** UTF-8, or the older Western European code that some stations still use. */
    static String decode(byte[] bytes) {
        int length = bytes.length;
        while (length > 0 && bytes[length - 1] == 0) length--;
        try {
            return Charset.forName("UTF-8").newDecoder().decode(ByteBuffer.wrap(bytes, 0, length)).toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, 0, length, Charset.forName("windows-1252"));
        }
    }

    @Override public boolean markSupported() { return false; }

    @Override public long skip(long count) { throw new UnsupportedOperationException(); }
}
