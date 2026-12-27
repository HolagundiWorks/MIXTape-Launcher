package com.codex.carbonaudio;

/**
 * The curves of the equalizer, and what LibVLC must be told so that they are heard as the faders show them.
 * Its ten filters are an octave wide and leak into each other: faders at +4 and -1 side by side gave +5 and +0.8.
 */
final class Tone {
    static final String[] PRESETS = {"FLAT", "BEATS", "ROCK", "VOCAL", "JAZZ", "CLASSIC", "ELECTRO"};
    static final int BANDS = 10;
    /** LibVLC lets the sound through unchanged at a preamp of 12 dB, not 0: at 0 it is 12 dB too quiet. */
    static final float UNCHANGED = 12f;
    /** Peaks grow a little more than the curve says. */
    private static final float MARGIN = 1f;
    private static final double RATE = 44100, MOST = 20;

    //                                       31    63   125   250   500    1k    2k    4k    8k   16k
    private static final float[][] CURVES = {{ 0,    0,    0,    0,    0,    0,    0,    0,    0,    0},
            /* BEATS: deep, not muddy  */    { 3,    5,    4,    0,   -2,   -1,    0,    1,    2,    2},
            /* ROCK: drums and guitars */    { 2,    3,    2,    0,   -2,   -1,    1,    3,    3,    2},
            /* VOCAL: speech up front  */    {-8,   -5,   -2,   -1,    0,    2,    3,    2,    0,   -2},
            /* JAZZ: warm              */    { 1,    2,    2,    1,   -1,   -1,    0,    1,    2,    1},
            /* CLASSIC: open and airy  */    { 0,    1,    1,    0,    0,   -1,   -1,    0,    2,    3},
            /* ELECTRO: bass and shine */    { 4,    5,    2,   -1,   -2,   -1,    0,    2,    4,    4}};

    // What each filter lets through at each band, and at points between them: real and imaginary parts.
    private static final int POINTS = 73;
    private static final double[][] BAND_RE = new double[BANDS][BANDS], BAND_IM = new double[BANDS][BANDS];
    private static final double[][] POINT_RE = new double[POINTS][BANDS], POINT_IM = new double[POINTS][BANDS];
    static {
        for (int band = 0; band < BANDS; band++) {
            for (int i = 0; i < BANDS; i++) filter(band, hertz(i), BAND_RE[i], BAND_IM[i]);
            for (int i = 0; i < POINTS; i++) filter(band, 31.25 * Math.pow(2, i / 8.0), POINT_RE[i], POINT_IM[i]);
        }
    }

    private Tone() { }

    static double hertz(int band) { return 31.25 * (1 << band); }

    /** The curve of a preset; an unknown name is flat. */
    static float[] preset(String name) {
        for (int i = 0; i < PRESETS.length; i++) if (PRESETS[i].equals(name)) return CURVES[i].clone();
        return new float[BANDS];
    }

    /** The gains for LibVLC's filters that together give the curve. */
    static float[] filters(float[] curve) {
        double[] gains = new double[BANDS];
        for (int i = 0; i < BANDS; i++) gains[i] = curve[i];
        for (int round = 0; round < 40; round++) {
            double[] now = gains.clone();
            for (int i = 0; i < BANDS; i++) {
                double off = curve[i] - heard(now, BAND_RE[i], BAND_IM[i]);
                gains[i] = Math.max(-MOST, Math.min(MOST, now[i] + .6 * off));
            }
        }
        float[] result = new float[BANDS];
        for (int i = 0; i < BANDS; i++) result[i] = (float) gains[i];
        return result;
    }

    /** As loud as these filters can be without distorting a station that already uses the full level. */
    static float preamp(float[] filters) {
        double[] gains = new double[BANDS];
        boolean flat = true;
        for (int i = 0; i < BANDS; i++) { gains[i] = filters[i]; flat &= Math.abs(filters[i]) < .01; }
        if (flat) return UNCHANGED;
        double most = 0;
        for (int i = 0; i < POINTS; i++) most = Math.max(most, heard(gains, POINT_RE[i], POINT_IM[i]));
        return (float) (UNCHANGED - most - MARGIN);
    }

    /** How much louder one band is heard, in dB, before the preamp. */
    static double heard(float[] filters, int band) {
        double[] gains = new double[BANDS];
        for (int i = 0; i < BANDS; i++) gains[i] = filters[i];
        return heard(gains, BAND_RE[band], BAND_IM[band]);
    }

    private static double heard(double[] gains, double[] re, double[] im) {
        double real = 1, imaginary = 0;
        for (int i = 0; i < BANDS; i++) {
            double part = Math.pow(10, gains[i] / 20) - 1;
            real += part * re[i];
            imaginary += part * im[i];
        }
        return 10 * Math.log10(Math.max(1e-12, real * real + imaginary * imaginary));
    }

    /** One of LibVLC's filters, y = 2 (a (x - x[-2]) + g y[-1] - b y[-2]), at one frequency. */
    private static void filter(int band, double hz, double[] re, double[] im) {
        double centre = 2 * Math.PI * hertz(band) / RATE, edge = centre / Math.sqrt(2);      // 3 dB less half an octave down
        double k = (Math.cos(edge) - Math.cos(centre)) / Math.sin(edge), b = .5 * (1 - k) / (1 + k), a = (.5 - b) / 2, g = (.5 + b) * Math.cos(centre);
        double w = 2 * Math.PI * Math.min(hz, RATE / 2) / RATE, c1 = Math.cos(w), s1 = -Math.sin(w), c2 = Math.cos(2 * w), s2 = -Math.sin(2 * w);
        double topRe = 2 * a * (1 - c2), topIm = -2 * a * s2;
        double lowRe = 1 - 2 * g * c1 + 2 * b * c2, lowIm = -2 * g * s1 + 2 * b * s2, size = lowRe * lowRe + lowIm * lowIm;
        re[band] = (topRe * lowRe + topIm * lowIm) / size;
        im[band] = (topIm * lowRe - topRe * lowIm) / size;
    }
}
