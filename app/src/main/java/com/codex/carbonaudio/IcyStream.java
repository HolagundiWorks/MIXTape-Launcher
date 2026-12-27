package com.codex.carbonaudio;

import android.os.ParcelFileDescriptor;

import java.io.FileDescriptor;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Fetches a stream, takes the names of the songs out of it and hands on the sound through a pipe. LibVLC does not name them over HTTPS. */
final class IcyStream implements Runnable {
    interface Listener extends IcyInputStream.Listener { void onLost(); }

    private final String url;
    private final Listener listener;
    private final ParcelFileDescriptor sound, feed;
    private volatile boolean closed;
    private volatile HttpURLConnection connection;

    IcyStream(String url, Listener listener) throws IOException {
        this.url = url;
        this.listener = listener;
        ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
        sound = pipe[0];
        feed = pipe[1];
    }

    FileDescriptor sound() { return sound.getFileDescriptor(); }

    void start() { new Thread(this, "stream").start(); }

    @Override public void run() {
        // Android refuses a redirect from HTTPS to HTTP here.
        try (OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(feed)) {
            HttpURLConnection http = (HttpURLConnection) new URL(url).openConnection();
            connection = http;
            http.setRequestProperty("Icy-MetaData", "1");
            http.setRequestProperty("User-Agent", "MIXTape/" + BuildConfig.VERSION_NAME);
            http.setRequestProperty("Accept-Encoding", "identity");
            http.setConnectTimeout(10_000);
            http.setReadTimeout(15_000);
            if (closed) return;
            if (http.getResponseCode() != 200) throw new IOException("Answer " + http.getResponseCode());
            try (InputStream in = new IcyInputStream(http.getInputStream(), http.getHeaderFieldInt("icy-metaint", 0), listener)) {
                byte[] part = new byte[4096];
                for (int count; !closed && (count = in.read(part)) >= 0; ) out.write(part, 0, count);
            }
        } catch (IOException | RuntimeException e) {
            if (!closed) listener.onLost();          // a stream that just ends is noticed by the player
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /** Before the player stops: nothing more is fetched. */
    void close() {
        closed = true;
        HttpURLConnection http = connection;
        if (http != null) http.disconnect();
    }

    /** After the player has stopped: lets go of a feed that waits for it. */
    void release() {
        try { sound.close(); } catch (IOException ignored) { }
    }
}
