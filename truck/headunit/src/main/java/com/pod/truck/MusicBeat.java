package com.pod.truck;

import android.content.Context;
import android.media.AudioManager;
import android.media.audiofx.Visualizer;

/**
 * The orb bumps to the big bass beats (ported from Pod's phone app, MusicBeat.java).
 *
 * While music plays and Pod is on screen, Android's Visualizer hands over the sound the phone is
 * playing (what goes to the speaker or headphones, not the mic) about 20 times a second as a
 * spectrum. A beat is the deep bass suddenly getting much stronger than over the last 1.5 s, and
 * among the strongest of the last 3 s, so only the heavy kicks count. The page asks pulse().
 */
class MusicBeat {
    private static MusicBeat instance;
    static synchronized MusicBeat get(Context c) {
        if (instance == null) instance = new MusicBeat(c.getApplicationContext());
        return instance;
    }

    // what the orb reads each frame
    volatile boolean on = false;
    volatile double level = 0;
    volatile int beat = 0;
    private long polledAt = 0;

    private final AudioManager audio;
    private Visualizer vis;
    private long askedAt = 0, lastBeatAt = 0, heardAt = 0;
    private int beats = 0;
    private double prev = 0, env = 0, top = 0.02;
    private final double[] flux = new double[30], levels = new double[60];   // 1.5 s and 3 s at 20 a second
    private int nFlux = 0, nLevels = 0;

    MusicBeat(Context c) { audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE); }

    /** {"on": music playing, "level": 0..1, "beat": counts up on each big beat} as JSON. */
    synchronized String pulse() {
        askedAt = System.currentTimeMillis();
        boolean music = (audio != null && audio.isMusicActive()) || MediaWatcher.playing;
        if (music && vis == null) start();
        if (!music && vis != null) stop();
        boolean on = music && vis != null && System.currentTimeMillis() - heardAt < 1500;
        double level = on ? Math.min(1, env / top) : 0;
        this.on = on; this.level = level; this.beat = beats;
        return "";
    }

    /** Called by the orb every frame; checks the music about 10 times a second. */
    void poll() {
        long now = System.currentTimeMillis();
        if (now - polledAt < 100) return;
        polledAt = now;
        pulse();
    }

    /** Pod went off screen: stop listening to the music. */
    synchronized void stop() {
        if (vis != null) try { vis.setEnabled(false); vis.release(); } catch (Exception ignored) { }
        vis = null;
    }

    private void start() {
        try {
            vis = new Visualizer(0);   // 0 = everything the phone is playing
            vis.setEnabled(false);
            vis.setCaptureSize(Visualizer.getCaptureSizeRange()[1]);
            vis.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED);
            vis.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                public void onWaveFormDataCapture(Visualizer v, byte[] w, int rate) { }
                public void onFftDataCapture(Visualizer v, byte[] fft, int rate) { feed(fft, rate / 1000, v.getCaptureSize()); }
            }, Visualizer.getMaxCaptureRate(), false, true);
            vis.setEnabled(true);
        } catch (Throwable e) {   // some phones don't allow it: the orb just won't bump
            vis = null;
        }
    }

    private synchronized void feed(byte[] fft, int sampleRate, int size) {
        if (vis == null || System.currentTimeMillis() - askedAt > 5000) return;   // the page stopped asking
        // fft: [re0, reN/2, re1, im1, re2, im2, ...]; bin k is k * rate / size Hz.
        double bass = 0, all = 0;
        int bins = size / 2;
        for (int k = 1; k < bins; k++) {
            double re = fft[2 * k], im = fft[2 * k + 1], e = re * re + im * im;
            double hz = (double) k * sampleRate / size;
            if (hz >= 35 && hz <= 120) bass += e;
            all += e;
        }
        long now = System.currentTimeMillis();
        if (all > 4) heardAt = now;
        double b = Math.log1p(bass / 100.0);
        double rise = Math.max(0, b - prev);
        prev = b;
        push(flux, rise, true);
        push(levels, b, false);
        int nf = Math.min(nFlux, flux.length), nl = Math.min(nLevels, levels.length);
        double mean = 0, sd = 0;
        for (int i = 0; i < nf; i++) mean += flux[i];
        mean /= Math.max(1, nf);
        for (int i = 0; i < nf; i++) sd += (flux[i] - mean) * (flux[i] - mean);
        sd = Math.sqrt(sd / Math.max(1, nf));
        int below = 0;
        for (int i = 0; i < nl; i++) if (levels[i] <= b) below++;
        boolean strong = nl == 0 || below >= nl * 0.8;
        if (rise > 0.2 && rise > mean + 2.0 * sd && now - lastBeatAt > 350 && strong) {
            beats++;
            lastBeatAt = now;
        }
        double loud = Math.sqrt(all / Math.max(1, bins));
        top = Math.max(Math.max(loud, top * 0.99), 0.02);
        env = Math.max(loud, env * 0.6);
    }

    private void push(double[] ring, double v, boolean isFlux) {
        int n = isFlux ? nFlux++ : nLevels++;
        ring[n % ring.length] = v;
    }
}
