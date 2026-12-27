package com.codex.carbonaudio;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import java.util.Random;

/** The feel and sound of the keys, switches and knob. The sounds are made here and, like touch sounds, are silent when the phone is. */
final class Clicks {
    static final int DOWN = 0, UP = 1, TICK = 2;
    static final int RATE = 44100;
    private final AudioTrack[][] all = new AudioTrack[3][];      // of each skin, made when it is first chosen
    private AudioTrack[] sounds = new AudioTrack[3];
    private final Vibrator vibrator;

    Clicks(Context context) {
        vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
    }

    /** Takes the sounds of a skin: metal, rubber or electronic. */
    void skin(int which) {
        if (all[which] != null) { sounds = all[which]; return; }
        sounds = all[which] = new AudioTrack[3];
        for (int kind = 0; kind < sounds.length; kind++) {
            short[] wave = wave(which, kind);
            try {
                AudioTrack track = new AudioTrack(
                        new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                        new AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                        wave.length * 2, AudioTrack.MODE_STATIC, 0);
                track.write(wave, 0, wave.length);
                sounds[kind] = track;
            } catch (RuntimeException silent) { /* the keys work without a sound too */ }
        }
    }

    /** A sound with its touch. */
    void play(int kind) {
        buzz(kind == DOWN ? 28 : 14);
        AudioTrack track = sounds[kind];
        if (track == null) return;
        try {
            if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) track.stop();
            track.reloadStaticData();
            track.play();
        } catch (IllegalStateException silent) { /* as above */ }
    }

    /** Only a touch. */
    void buzz(int milliseconds) {
        if (vibrator == null || !vibrator.hasVibrator()) return;
        if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createOneShot(milliseconds, VibrationEffect.DEFAULT_AMPLITUDE));
        else vibrator.vibrate(milliseconds);
    }

    void release() {
        for (AudioTrack[] some : all) if (some != null) for (AudioTrack track : some) if (track != null) track.release();
    }

    /**
     * What each sound is made of: its length in seconds; a tone (hertz, strength, how fast it dies away); a second tone likewise;
     * and noise (strength, how fast it dies away, how sharp it is from 0 to 1).
     */
    private static final double[][][] MADE_OF = {
            {{.095, 190, .5, 55, 2730, .16, 60, .5, 420, .45},           // SILVER: a metal key falls on its stop and rings a little
             {.07, 310, .3, 85, 3400, .1, 75, .34, 520, .45},
             {.03, 1900, .24, 260, 4600, .12, 200, .3, 900, .7}},
            {{.085, 150, .62, 48, 290, .3, 70, .5, 130, .07},            // BLACK: rubber, a soft dull thud
             {.055, 210, .36, 80, 400, .14, 100, .36, 190, .08},
             {.022, 520, .3, 230, 900, .1, 300, .35, 420, .14}},
            {{.075, 880, .42, 60, 1760, .12, 90, 0, 1, 1},               // MODERN: clean electronic tones, a higher one on the way up
             {.055, 1320, .28, 85, 2640, .07, 120, 0, 1, 1},
             {.02, 2640, .24, 260, 5280, .05, 400, 0, 1, 1}}};

    /** The sound of a key going down, a key coming up or a step of the knob in one of the skins. */
    static short[] wave(int skin, int kind) {
        double[] of = MADE_OF[skin][kind];
        short[] wave = new short[(int) (RATE * of[0])];
        Random noise = new Random(3);
        double before = 0;
        for (int i = 0; i < wave.length; i++) {
            double t = i / (double) RATE;
            before += of[9] * (noise.nextDouble() * 2 - 1 - before);                             // takes the sharpness off the noise
            double value = of[2] * Math.exp(-t * of[3]) * Math.sin(2 * Math.PI * of[1] * t)
                    + of[5] * Math.exp(-t * of[6]) * Math.sin(2 * Math.PI * of[4] * t)
                    + of[7] * Math.exp(-t * of[8]) * before / Math.sqrt(of[9]);
            double ends = Math.min(1, Math.min(i / 20.0, (wave.length - 1 - i) / 200.0));       // no crack at either end
            wave[i] = (short) Math.round(32767 * Math.max(-1, Math.min(1, value * ends)));
        }
        return wave;
    }
}
