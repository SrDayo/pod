package com.pod.truck;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * What song is playing. With "notification access" allowed, Android tells Pod about every app that
 * plays music (the unit's Bluetooth music app included) and its song and artist. Without it, Pod
 * still catches the song from the Bluetooth broadcasts some units send.
 */
public class MediaWatcher extends NotificationListenerService {
    static volatile String title = "", artist = "";
    static volatile boolean playing = false;
    static volatile long changedAt = 0;
    private static MediaController current;

    private MediaSessionManager msm;
    private final List<MediaController> watched = new ArrayList<>();
    private final MediaController.Callback onChange = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) { pick(); }
        @Override public void onPlaybackStateChanged(PlaybackState s) { pick(); }
        @Override public void onSessionDestroyed() { pick(); }
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener onSessions =
        new MediaSessionManager.OnActiveSessionsChangedListener() {
            @Override public void onActiveSessionsChanged(List<MediaController> list) { watch(list); }
        };

    /** Has the user allowed notification access (needed for song names from every app)? */
    static boolean allowed(Context c) {
        try {
            String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
            return s != null && s.contains(c.getPackageName());
        } catch (Throwable t) { return false; }
    }

    static void set(String t, String a, boolean p) {
        if (t != null && t.length() > 0) title = t;
        if (a != null) artist = a;
        playing = p;
        changedAt = SystemClock.uptimeMillis();
    }

    @Override public void onListenerConnected() {
        try {
            msm = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            ComponentName me = new ComponentName(this, MediaWatcher.class);
            msm.addOnActiveSessionsChangedListener(onSessions, me);
            watch(msm.getActiveSessions(me));
        } catch (Throwable ignored) { }
    }

    @Override public void onListenerDisconnected() {
        try { if (msm != null) msm.removeOnActiveSessionsChangedListener(onSessions); } catch (Throwable ignored) { }
        watch(new ArrayList<MediaController>());
    }

    private void watch(List<MediaController> list) {
        for (MediaController c : watched) try { c.unregisterCallback(onChange); } catch (Throwable ignored) { }
        watched.clear();
        if (list != null) for (MediaController c : list) {
            if (getPackageName().equals(c.getPackageName())) continue;
            try { c.registerCallback(onChange); watched.add(c); } catch (Throwable ignored) { }
        }
        pick();
    }

    /** Show the app that's playing; if none is, the one shown last. */
    private void pick() {
        MediaController best = null;
        for (MediaController c : watched) {
            PlaybackState s = c.getPlaybackState();
            if (s != null && s.getState() == PlaybackState.STATE_PLAYING) { best = c; break; }
        }
        if (best == null && current != null)
            for (MediaController c : watched) if (c.getPackageName().equals(current.getPackageName())) best = c;
        if (best == null && !watched.isEmpty()) best = watched.get(0);
        current = best;
        if (best == null) { playing = false; return; }
        MediaMetadata m = best.getMetadata();
        PlaybackState s = best.getPlaybackState();
        String t = null, a = null;
        if (m != null) {
            t = m.getString(MediaMetadata.METADATA_KEY_TITLE);
            if (t == null) t = m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
            a = m.getString(MediaMetadata.METADATA_KEY_ARTIST);
            if (a == null) a = m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
            if (a == null) a = m.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        }
        set(t, a == null ? "" : a, s != null && s.getState() == PlaybackState.STATE_PLAYING);
    }

    /** Play/pause, next or previous: through the playing app if we know it, else as a media key. */
    static void control(Context c, int keyCode) {
        MediaController mc = current;
        if (mc != null) {
            try {
                MediaController.TransportControls t = mc.getTransportControls();
                if (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) t.skipToNext();
                else if (keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) t.skipToPrevious();
                else if (playing) t.pause(); else t.play();
                return;
            } catch (Throwable ignored) { }
        }
        key(c, keyCode);
    }

    static void key(Context c, int keyCode) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(AUDIO_SERVICE);
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
        } catch (Throwable ignored) { }
    }

    // ---- without notification access: the broadcasts some units and players send --------

    /** Listen for song changes that come as broadcasts (Bluetooth AVRCP, and old-style players). */
    static void listenForBroadcasts(Context c) {
        IntentFilter f = new IntentFilter();
        f.addAction("android.bluetooth.avrcp-controller.profile.action.TRACK_EVENT");
        f.addAction("com.android.music.metachanged");
        f.addAction("com.android.music.playstatechanged");
        try {
            c.registerReceiver(new BroadcastReceiver() {
                @Override public void onReceive(Context ctx, Intent i) { fromBroadcast(i); }
            }, f);
        } catch (Throwable ignored) { }
    }

    private static void fromBroadcast(Intent i) {
        if (current != null) return;   // notification access gives better info
        try {
            Object m = i.getParcelableExtra("android.bluetooth.avrcp-controller.profile.extra.METADATA");
            Object p = i.getParcelableExtra("android.bluetooth.avrcp-controller.profile.extra.PLAYBACK");
            if (m instanceof MediaMetadata || p instanceof PlaybackState) {
                MediaMetadata mm = m instanceof MediaMetadata ? (MediaMetadata) m : null;
                boolean play = p instanceof PlaybackState ? ((PlaybackState) p).getState() == PlaybackState.STATE_PLAYING : playing;
                set(mm == null ? null : mm.getString(MediaMetadata.METADATA_KEY_TITLE),
                    mm == null ? null : mm.getString(MediaMetadata.METADATA_KEY_ARTIST), play);
                return;
            }
            String t = i.getStringExtra("track");
            if (t != null) set(t, i.getStringExtra("artist"), i.getBooleanExtra("playing", true));
        } catch (Throwable ignored) { }
    }
}
