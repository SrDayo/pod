package com.pod.truck;

import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.HashMap;
import java.util.Locale;

/** Pod's voice: reads messages aloud through the truck speakers, turning the music down while he talks. */
final class Speaker implements TextToSpeech.OnInitListener {
    private static Speaker instance;

    private final Context ctx;
    private final AudioManager audio;
    private TextToSpeech tts;
    private volatile int ready = 0;  // 0 starting, 1 ready, -1 no voice on this unit
    private String pending;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Backup: some units never say "done talking", which would leave the music turned off. */
    private final Runnable giveBack = new Runnable() { @Override public void run() { OrbView.state = "idle"; release(); } };
    private final AudioManager.OnAudioFocusChangeListener focus = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) { }
    };

    static synchronized Speaker get(Context c) {
        if (instance == null) instance = new Speaker(c.getApplicationContext());
        return instance;
    }

    private Speaker(Context ctx) {
        this.ctx = ctx;
        this.audio = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        try { tts = new TextToSpeech(ctx, this); } catch (Throwable t) { ready = -1; }
    }

    static boolean enabled(Context c) { return PodService.prefs(c).getBoolean("speak", true); }

    /** "ready", "starting" or "missing", for the settings panel. */
    String status() { return ready == 1 ? "ready" : ready == 0 ? "starting" : "missing"; }

    @Override public void onInit(int status) {
        if (status != TextToSpeech.SUCCESS || tts == null) { ready = -1; return; }
        try {
            int r = tts.setLanguage(Locale.US);
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) tts.setLanguage(Locale.getDefault());
            tts.setSpeechRate(1.0f);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { OrbView.state = "speak"; }
                @Override public void onDone(String id) { OrbView.state = "idle"; release(); }
                @Override public void onError(String id) { OrbView.state = "idle"; release(); }
            });
        } catch (Throwable ignored) { }
        ready = 1;
        String p;
        synchronized (this) { p = pending; pending = null; }
        if (p != null) speakNow(p);
    }

    /** Speaks even if reading messages out loud is off (the hello when the truck starts). */
    void sayAlways(String line) {
        if (ready == 1) speakNow(line);
        else if (ready == 0) synchronized (this) { pending = line; }
    }

    void say(String title, String text) {
        if (!enabled(ctx)) return;
        String line = text == null || text.length() == 0 ? title : title + ". " + text;
        if (ready == 1) speakNow(line);
        else if (ready == 0) synchronized (this) { pending = line; }
    }

    @SuppressWarnings("deprecation")
    private void speakNow(String line) {
        try {
            audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
        } catch (Throwable ignored) { }
        HashMap<String, String> p = new HashMap<>();
        p.put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "pod");
        p.put(TextToSpeech.Engine.KEY_PARAM_STREAM, String.valueOf(AudioManager.STREAM_MUSIC));
        // about 2.5 words a second, plus a little, never more than 30 seconds
        long ms = Math.min(30000, 3000 + line.split("\\s+").length * 400L);
        main.removeCallbacks(giveBack);
        main.postDelayed(giveBack, ms);
        try { tts.speak(line, TextToSpeech.QUEUE_FLUSH, p); } catch (Throwable t) { release(); }
    }

    @SuppressWarnings("deprecation")
    private void release() {
        main.removeCallbacks(giveBack);
        try { audio.abandonAudioFocus(focus); } catch (Throwable ignored) { }
    }
}
