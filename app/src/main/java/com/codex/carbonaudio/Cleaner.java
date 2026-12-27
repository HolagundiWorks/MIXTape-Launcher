package com.codex.carbonaudio;

import android.annotation.TargetApi;
import android.media.audiofx.DynamicsProcessing;
import android.os.Build;

/**
 * Cleans the sound with Android's own Dynamics Processing effect. In each of six bands it turns down what is so quiet that it is
 * noise rather than music, and evens out the rest a little; then it stops the peaks. It cannot bring back what a station left out.
 */
final class Cleaner {
    private static final int CHANNELS = 2;
    //                                          rumble   bass  voice   clear   hiss    air
    private static final float[] UP_TO =       {    80,   250,  1000,   4000,  8000, 20000};      // Hz
    /** Below this level, in dB, a band holds noise: it is turned down by twice as much as it falls short. For LIGHT and STRONG. */
    private static final float[][] NOISE_BELOW = {{ -58, -62, -64, -63, -60, -57}, { -50, -54, -55, -51, -47, -44}};
    /** What the highest tones lose, where weak streams hiss and warble most. */
    private static final float[] TOP = {0, -4};
    private static final float EXPAND = 3f, EVEN_ABOVE = -28f, EVEN_BY = 1.5f, MAKE_UP = 2f;
    static final int OFF = 0, LIGHT = 1, STRONG = 2;
    static final String[] NAMES = {"OFF", "LIGHT", "STRONG"};

    private final DynamicsProcessing effect;

    static boolean available() { return Build.VERSION.SDK_INT >= 28; }

    /**
     * LibVLC puts the same effect on the sound of each stream, takes it over and turns it off; it plays nothing if it cannot. So the
     * last one made has it: lost is called when that is LibVLC, and a new Cleaner has to be made then.
     * Throws a RuntimeException on a phone that lacks the effect.
     */
    @TargetApi(28) Cleaner(int session, int strength, Runnable lost) {
        DynamicsProcessing.Eq before = new DynamicsProcessing.Eq(true, true, 3);
        before.setBand(0, new DynamicsProcessing.EqBand(true, 30, -18));      // too deep to be music
        before.setBand(1, new DynamicsProcessing.EqBand(true, 12000, 0));
        before.setBand(2, new DynamicsProcessing.EqBand(true, 20000, TOP[strength - 1]));
        DynamicsProcessing.Mbc bands = new DynamicsProcessing.Mbc(true, true, UP_TO.length);
        for (int i = 0; i < UP_TO.length; i++) {
            boolean low = UP_TO[i] <= 250;
            bands.setBand(i, new DynamicsProcessing.MbcBand(true, UP_TO[i], low ? 20 : 8, low ? 300 : 180,
                    EVEN_BY, EVEN_ABOVE, 6, NOISE_BELOW[strength - 1][i], EXPAND, 0, MAKE_UP));
        }
        DynamicsProcessing.Limiter peaks = new DynamicsProcessing.Limiter(true, true, 0, 1, 60, 20, -1.5f, 0);
        effect = new DynamicsProcessing(0, session, new DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, CHANNELS, true, 3, true, UP_TO.length, false, 0, true)
                .setPreferredFrameDuration(10).setPreEqAllChannelsTo(before).setMbcAllChannelsTo(bands).setLimiterAllChannelsTo(peaks).build());
        effect.setControlStatusListener((which, ours) -> { if (!ours) lost.run(); });
        effect.setEnabled(true);
    }

    @TargetApi(28) void release() {
        effect.setControlStatusListener(null);
        effect.setEnabled(false);      // LibVLC may still hold it, with these settings
        effect.release();
    }
}
