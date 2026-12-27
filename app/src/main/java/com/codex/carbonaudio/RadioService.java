package com.codex.carbonaudio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.NetworkRequest;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.interfaces.IMedia;

import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Plays the stations, also with the screen off, with the media notification and lock-screen controls. */
public final class RadioService extends Service {
    enum State { STOPPED, CONNECTING, PLAYING, PAUSED_BY_OTHER, OFFLINE, FAILED }

    interface Listener { void onRadioChanged(); }

    final class LocalBinder extends Binder { RadioService service() { return RadioService.this; } }

    private static final String PLAY = "play", STOP = "stop", NEXT = "next", PREVIOUS = "previous", CLOSE = "close";
    private static final String CHANNEL = "playback";
    private static final int NOTIFICATION = 1;
    /** A station that is silent this long is tried again; after the last try it counts as not answering. */
    private static final long SILENCE_MS = 20_000, RETRY_MS = 2_000;
    private static final int TRIES = 3;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<Station> failed = new HashSet<>();
    private List<Station> stations = Collections.emptyList();
    private Station station;
    private State state = State.STOPPED;
    private NowPlaying nowPlaying = NowPlaying.NOTHING;
    private int buffered, tries;
    private boolean played, foreground, noisyRegistered, focusHeld;
    private long lastSound;
    private Listener listener;

    // LibVLC can wait for the network in stop() and play(), so it is only called on its own thread.
    private HandlerThread engineThread;
    private Handler engine;
    private LibVLC libVLC;
    private MediaPlayer player;
    private Media media;
    private Cleaner cleaner;
    private final Runnable cleanAgain = () -> clean(cleaning());
    private int soundSession;
    private volatile IcyStream stream;
    /** Counts the streams asked for; events of an earlier one are ignored. */
    private volatile int asked;
    private int live;

    private AudioManager audio;
    private AudioFocusRequest focusRequest;
    private ConnectivityManager connectivity;
    private NotificationManager notifications;
    private MediaSession session;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;

    @Override public void onCreate() {
        super.onCreate();
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        connectivity = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        notifications = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        wakeLock = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mixtape:radio");
        wakeLock.setReferenceCounted(false);
        wifiLock = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE))
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "mixtape:radio");
        wifiLock.setReferenceCounted(false);
        try (InputStreamReader in = new InputStreamReader(getAssets().open("stations.txt"), "UTF-8")) {
            stations = Station.read(in);
        } catch (IOException e) {
            throw new IllegalStateException("The list of stations cannot be read", e);
        }
        SharedPreferences saved = getSharedPreferences("radio", MODE_PRIVATE);
        String url = saved.getString("station", "");
        for (Station one : stations) if (one.url.equals(url)) station = one;

        soundSession = audio.generateAudioSessionId();
        LibVLC.loadLibraries();
        engineThread = new HandlerThread("radio");
        engineThread.start();
        engine = new Handler(engineThread.getLooper());
        engine.post(() -> {
            ArrayList<String> options = new ArrayList<>();
            options.add("--no-video");
            options.add("--audiotrack-session-id=" + soundSession);      // where the cleaner is
            libVLC = new LibVLC(this, options);
            libVLC.setUserAgent("MIXTape", "MIXTape/" + BuildConfig.VERSION_NAME);
            player = new MediaPlayer(libVLC);
            player.setEventListener(this::onPlayerEvent);
            clean(cleaning());
        });
        startSession();
        connectivity.registerNetworkCallback(new NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), network);
    }

    @Override public IBinder onBind(Intent intent) { return new LocalBinder(); }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null || intent.getAction() == null ? "" : intent.getAction();
        // A service started from the notification must show itself at once, also when it then has little to do.
        if (action.equals(PLAY) || action.equals(NEXT) || action.equals(PREVIOUS)) showForeground();
        switch (action) {
            case PLAY: play(station); break;
            case NEXT: skip(1); break;
            case PREVIOUS: skip(-1); break;
            case STOP: stop(); break;
            case CLOSE: played = false; stop(); notifications.cancel(NOTIFICATION); stopSelf(); break;
            default: break;
        }
        return START_NOT_STICKY;
    }

    @Override public void onTaskRemoved(Intent root) {
        if (!wanted()) { notifications.cancel(NOTIFICATION); stopSelf(); }
    }

    @Override public void onDestroy() {
        connectivity.unregisterNetworkCallback(network);
        stop();
        main.removeCallbacksAndMessages(null);
        notifications.cancel(NOTIFICATION);
        session.release();
        engine.post(() -> {
            player.setEventListener(null);
            halt();
            clean(Cleaner.OFF);
            if (media != null) media.release();
            player.release();
            libVLC.release();
        });
        engineThread.quitSafely();
        super.onDestroy();
    }

    // What the screen shows and asks for

    void setListener(Listener value) { listener = value; }
    List<Station> stations() { return stations; }
    Station station() { return station; }
    State state() { return state; }
    NowPlaying nowPlaying() { return nowPlaying; }
    int buffered() { return buffered; }
    boolean hasFailed(Station one) { return failed.contains(one); }
    /** Which one of its group a station is, from 0. */
    int placeInGroup(Station one) { return Station.inGroup(stations, one.group).indexOf(one); }
    /** Whether the user asked for sound, even if there is none at the moment. */
    boolean wanted() { return state != State.STOPPED && state != State.FAILED; }

    void setEqualizer(MediaPlayer.Equalizer equalizer) { engine.post(() -> player.setEqualizer(equalizer)); }

    /** How strongly the sound is cleaned; LIGHT unless chosen otherwise. */
    int cleaning() { return getSharedPreferences("radio", MODE_PRIVATE).getInt("cleaner", Cleaner.LIGHT); }

    void setCleaning(int strength) {
        getSharedPreferences("radio", MODE_PRIVATE).edit().putInt("cleaner", strength).apply();
        engine.post(() -> clean(strength));
    }

    /** On the engine's thread. */
    private void clean(int strength) {
        engine.removeCallbacks(cleanAgain);
        if (cleaner != null) cleaner.release();
        cleaner = null;
        if (strength == Cleaner.OFF || !Cleaner.available()) return;
        try {
            cleaner = new Cleaner(soundSession, strength, () -> {
                engine.removeCallbacks(cleanAgain);
                engine.postDelayed(cleanAgain, 300);      // LibVLC is done with it by then
            });
        } catch (RuntimeException e) {               // a phone without the effect plays the sound as it is
            Log.w("MIXTape", "The sound cannot be cleaned", e);
        }
    }

    void toggle() { if (wanted()) stop(); else play(station); }

    void skip(int direction) {
        play(Station.beside(stations, station, direction));
    }

    void play(Station chosen) {
        if (chosen == null) chosen = Station.beside(stations, null, 1);
        if (chosen == null) return;
        station = chosen;
        getSharedPreferences("radio", MODE_PRIVATE).edit().putString("station", chosen.url).apply();
        // Started as well as bound, so that it goes on when the screen is closed.
        try {
            Intent self = new Intent(this, RadioService.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(self); else startService(self);
            showForeground();
        } catch (IllegalStateException e) {          // Android refuses it to an app that is out of sight
            stop();
            return;
        }
        played = true;
        if (!takeFocus()) {                          // for example during a phone call
            silence();
            setState(State.STOPPED);
            return;
        }
        if (!noisyRegistered) {
            registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
            noisyRegistered = true;
        }
        wakeLock.acquire();
        wifiLock.acquire();
        tries = 0;
        connect();
    }

    void stop() {
        silence();
        leaveFocus();
        setState(State.STOPPED);
    }

    // The stream

    private void connect() {
        main.removeCallbacks(retry);
        nowPlaying = NowPlaying.NOTHING;
        buffered = 0;
        if (!online()) {
            silence();
            setState(State.OFFLINE);
            return;
        }
        final int mine = ++asked;
        final String url = station.url;
        lastSound = SystemClock.elapsedRealtime();
        stereo = false;
        setState(State.CONNECTING);
        main.removeCallbacks(watch);
        main.postDelayed(watch, 1000);
        engine.post(() -> {
            if (mine != asked) return;               // another station was chosen meanwhile
            halt();
            Media next;
            if (Uri.parse(url).getPath().endsWith(".m3u8")) {
                next = new Media(libVLC, Uri.parse(url));
            } else {
                try {
                    stream = new IcyStream(url, new IcyStream.Listener() {
                        @Override public void onTitle(String title) { main.post(() -> { if (mine == asked) heard(title); }); }
                        @Override public void onLost() { main.post(() -> { if (mine == asked) tryAgain(); }); }
                    });
                } catch (IOException e) {
                    main.post(() -> { if (mine == asked) tryAgain(); });
                    return;
                }
                next = new Media(libVLC, stream.sound());
            }
            next.addOption(":no-video");
            // Three seconds of sound in hand. LibVLC takes 1.5 unless the stream itself says so.
            next.addOption(":network-caching=3000");
            next.addOption(":file-caching=3000");       // for the pipe of IcyStream
            next.setEventListener(event -> {
                if (event.type == IMedia.Event.MetaChanged && mine == asked && stream == null) heard(next.getMeta(IMedia.Meta.NowPlaying));
            });
            player.setMedia(next);
            if (media != null) { media.setEventListener(null); media.release(); }
            media = next;
            // Events reach the main thread in order, so those of the stream before are already in its queue.
            main.post(() -> live = mine);
            player.play();
            if (stream != null) stream.start();
        });
    }

    /** On the engine's thread: ends the sound and the stream behind it. */
    private void halt() {
        if (stream != null) stream.close();
        player.stop();
        if (stream != null) stream.release();
        stream = null;
    }

    private void silence() {
        asked++;
        main.removeCallbacks(retry);
        main.removeCallbacks(watch);
        engine.post(this::halt);
        nowPlaying = NowPlaying.NOTHING;
    }

    private void onPlayerEvent(MediaPlayer.Event event) {
        if (live != asked) return;
        switch (event.type) {
            case MediaPlayer.Event.Buffering:
                int before = buffered;
                buffered = (int) (event.getBuffering() / 10) * 10;        // in steps, as each one draws the screen anew
                if (buffered < 100 && state == State.PLAYING) setState(State.CONNECTING);
                else if (state == State.CONNECTING && buffered != before) changed();
                break;
            case MediaPlayer.Event.TimeChanged:
                lastSound = SystemClock.elapsedRealtime();
                if (state == State.CONNECTING) {
                    tries = 0;
                    failed.remove(station);
                    setState(State.PLAYING);
                    countChannels(asked);
                }
                break;
            case MediaPlayer.Event.EncounteredError:
            case MediaPlayer.Event.EndReached:       // a live stream has no end: the connection was lost
                tryAgain();
                break;
            default: break;
        }
    }

    /** Asks the player whether the stream has two channels. */
    private void countChannels(int mine) {
        engine.post(() -> {
            int channels = 0;
            for (int i = 0; mine == asked && media != null && i < media.getTrackCount(); i++) {
                IMedia.Track track = media.getTrack(i);
                if (track instanceof IMedia.AudioTrack) channels = Math.max(channels, ((IMedia.AudioTrack) track).channels);
            }
            final boolean two = channels > 1;
            main.post(() -> { if (mine == asked) { stereo = two; changed(); } });
        });
    }
    private boolean stereo;
    boolean stereo() { return stereo && state == State.PLAYING; }

    private void heard(String text) {
        NowPlaying found = NowPlaying.parse(text, station.name, station.titleFirst);
        if (found.title.equals(nowPlaying.title) && found.artist.equals(nowPlaying.artist)
                && found.programme.equals(nowPlaying.programme)) return;
        nowPlaying = found;
        updateSession();
        updateNotification();
        changed();
    }

    private void tryAgain() {
        asked++;                                     // nothing more from this try
        main.removeCallbacks(watch);
        if (!online()) {
            silence();
            setState(State.OFFLINE);
        } else if (++tries < TRIES) {
            nowPlaying = NowPlaying.NOTHING;
            setState(State.CONNECTING);
            main.postDelayed(retry, RETRY_MS);
        } else {
            failed.add(station);
            silence();
            leaveFocus();
            setState(State.FAILED);
        }
    }

    private final Runnable retry = this::connect;

    private final Runnable watch = new Runnable() {
        @Override public void run() {
            if (SystemClock.elapsedRealtime() - lastSound > SILENCE_MS) tryAgain();
            else main.postDelayed(this, 1000);
        }
    };

    // The network

    private boolean online() {
        NetworkInfo active = connectivity.getActiveNetworkInfo();
        return active != null && active.isConnected();
    }

    private final ConnectivityManager.NetworkCallback network = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network found) {
            main.post(() -> { if (state == State.OFFLINE) { tries = 0; connect(); } });
        }
        @Override public void onLost(Network gone) {
            // Given a moment, as the phone may be moving from Wi-Fi to mobile data.
            main.postDelayed(() -> {
                if ((state == State.PLAYING || state == State.CONNECTING) && !online()) {
                    silence();
                    setState(State.OFFLINE);
                }
            }, 1500);
        }
    };

    // Other apps' sound and the headphones

    private final AudioManager.OnAudioFocusChangeListener focus = change -> {
        if (change == AudioManager.AUDIOFOCUS_LOSS) {
            focusHeld = false;
            if (wanted()) stop();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            if (wanted()) { silence(); setState(State.PAUSED_BY_OTHER); }
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            engine.post(() -> player.setVolume(30));
        } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
            engine.post(() -> player.setVolume(100));
            if (state == State.PAUSED_BY_OTHER) { tries = 0; connect(); }
        }
    };

    private boolean takeFocus() {
        if (focusHeld) return true;
        int answer;
        if (Build.VERSION.SDK_INT >= 26) {
            if (focusRequest == null) focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setOnAudioFocusChangeListener(focus, main).build();
            answer = audio.requestAudioFocus(focusRequest);
        } else {
            answer = audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        }
        focusHeld = answer == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if (focusHeld) engine.post(() -> player.setVolume(100));
        return focusHeld;
    }

    private void leaveFocus() {
        if (Build.VERSION.SDK_INT >= 26) { if (focusRequest != null) audio.abandonAudioFocusRequest(focusRequest); }
        else audio.abandonAudioFocus(focus);
        focusHeld = false;
        if (noisyRegistered) { unregisterReceiver(noisy); noisyRegistered = false; }
        wakeLock.release();
        if (wifiLock.isHeld()) wifiLock.release();
    }

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { stop(); }
    };

    // The lock screen, headset buttons and notification

    private void startSession() {
        session = new MediaSession(this, "MIXTape");
        if (Build.VERSION.SDK_INT < 26) session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setSessionActivity(openApp());
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { play(station); }
            // Live radio cannot be held, so pausing stops it and playing joins it again.
            @Override public void onPause() { stop(); }
            @Override public void onStop() { stop(); }
            @Override public void onSkipToNext() { skip(1); }
            @Override public void onSkipToPrevious() { skip(-1); }
        });
        updateSession();
    }

    private void setState(State value) {
        state = value;
        updateSession();
        updateNotification();
        changed();
    }

    private void changed() { if (listener != null) listener.onRadioChanged(); }

    private void updateSession() {
        int shown;
        switch (state) {
            case PLAYING: shown = PlaybackState.STATE_PLAYING; break;
            case CONNECTING: case OFFLINE: shown = PlaybackState.STATE_BUFFERING; break;
            case PAUSED_BY_OTHER: shown = PlaybackState.STATE_PAUSED; break;
            case FAILED: shown = PlaybackState.STATE_ERROR; break;
            default: shown = PlaybackState.STATE_STOPPED;
        }
        PlaybackState.Builder playback = new PlaybackState.Builder()
                .setState(shown, PlaybackState.PLAYBACK_POSITION_UNKNOWN, state == State.PLAYING ? 1 : 0)
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_STOP | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS);
        if (state == State.FAILED) playback.setErrorMessage(statusText());
        session.setPlaybackState(playback.build());
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, titleText())
                .putString(MediaMetadata.METADATA_KEY_ARTIST, detailText())
                .putLong(MediaMetadata.METADATA_KEY_DURATION, -1)
                .build());
        session.setActive(played);
    }

    /** The song, or else the programme, or else the station. */
    String titleText() {
        if (nowPlaying.isSong()) return nowPlaying.title;
        if (!nowPlaying.programme.isEmpty()) return nowPlaying.programme;
        return station == null ? "Choose a station" : station.name;
    }

    /** The artist and the station, without repeating the title. */
    String detailText() {
        if (station == null) return stations.size() + " stations";
        if (nowPlaying.isSong()) return nowPlaying.artist.isEmpty() ? station.name : nowPlaying.artist + "  •  " + station.name;
        return nowPlaying.programme.isEmpty() ? station.group + "  •  " + station.place : station.name;
    }

    String statusText() {
        switch (state) {
            case PLAYING: return "LIVE";
            case CONNECTING: return tries > 0 ? "CONNECTING AGAIN" : buffered > 0 && buffered < 100 ? "BUFFERING " + buffered + "%" : "CONNECTING";
            case PAUSED_BY_OTHER: return "PAUSED FOR ANOTHER APP";
            case OFFLINE: return "NO INTERNET  •  WAITING FOR A CONNECTION";
            case FAILED: return "STATION NOT ANSWERING  •  TRY AGAIN OR CHOOSE ANOTHER";
            default: return "STOPPED";
        }
    }

    private PendingIntent openApp() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private PendingIntent command(String action) {
        Intent intent = new Intent(this, RadioService.class).setAction(action);
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        boolean starts = action.equals(PLAY) || action.equals(NEXT) || action.equals(PREVIOUS);
        return starts && Build.VERSION.SDK_INT >= 26
                ? PendingIntent.getForegroundService(this, 0, intent, flags) : PendingIntent.getService(this, 0, intent, flags);
    }

    private Notification.Action button(int icon, String name, String action) {
        return new Notification.Action.Builder(icon, name, command(action)).build();
    }

    private Notification notification() {
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "Radio playback", NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            notifications.createNotificationChannel(channel);
            builder = new Notification.Builder(this, CHANNEL);
        } else {
            builder = new Notification.Builder(this);
        }
        builder.setSmallIcon(R.drawable.logo_small).setContentTitle(titleText()).setContentText(detailText())
                .setContentIntent(openApp()).setDeleteIntent(command(CLOSE))
                .setVisibility(Notification.VISIBILITY_PUBLIC).setShowWhen(false).setOngoing(wanted())
                .addAction(button(R.drawable.ic_material_skip_previous, "Previous station", PREVIOUS))
                .addAction(wanted() ? button(R.drawable.ic_material_stop, "Stop", STOP) : button(R.drawable.ic_material_play, "Play", PLAY))
                .addAction(button(R.drawable.ic_material_skip_next, "Next station", NEXT))
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
        if (state != State.PLAYING) builder.setSubText(statusText());
        return builder.build();
    }

    private void showForeground() {
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NOTIFICATION, notification());
        foreground = true;
    }

    private void updateNotification() {
        if (!foreground) return;
        notifications.notify(NOTIFICATION, notification());
        if (!wanted()) {                             // stays in the shade to play again, but can be swiped away
            if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_DETACH);
            else stopForeground(false);
            foreground = false;
        }
    }
}
