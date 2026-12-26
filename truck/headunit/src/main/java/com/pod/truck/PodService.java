package com.pod.truck;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import org.json.JSONObject;

/**
 * Runs in the background from startup. Listens for Pod's messages (sent by the
 * Pod Link app on your phone) and shows them on screen.
 */
public class PodService extends Service {
    static final int PORT = 8787;
    static final String ACTION_MESSAGE = "com.pod.truck.MESSAGE";

    static volatile String lastTitle = "", lastText = "";
    static volatile long lastAt = 0;
    static volatile boolean listening = false;
    static volatile String problem = "";

    private final MiniHttp http = new MiniHttp();
    private Handler main;
    private Popup popup;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("pod", MODE_PRIVATE); }

    @Override public void onCreate() {
        super.onCreate();
        main = new Handler(Looper.getMainLooper());
        popup = new Popup(this);
        Speaker.get(this);   // start the voice early so the first message isn't delayed
        History.Item last = History.latest(this);
        if (last != null && lastAt == 0) { lastTitle = last.title; lastText = last.text; lastAt = last.at; }
        try { startForeground(1, Compat.notification(this, "Waiting for Pod")); } catch (Throwable ignored) { }
        listen();
        BtMusic.listen(this);
        Trip.start(this);
        MediaWatcher.listenForBroadcasts(this);
    }

    private void listen() {
        try {
            http.start(PORT, new MiniHttp.Handler() {
                @Override public MiniHttp.Response handle(MiniHttp.Request r) { return onRequest(r); }
            });
            listening = true;
            problem = "";
        } catch (Exception e) {
            listening = false;
            problem = "Can't listen yet: " + e.getMessage();
            main.postDelayed(new Runnable() { @Override public void run() { listen(); } }, 5000);
        }
    }

    private MiniHttp.Response onRequest(MiniHttp.Request r) {
        if (r.path.startsWith("/ping")) return new MiniHttp.Response(200, "{\"ok\":true,\"app\":\"pod-truck\"}");
        boolean isState = r.path.startsWith("/state");
        if (!"POST".equals(r.method) || !(r.path.startsWith("/notify") || isState))
            return new MiniHttp.Response(404, "{\"error\":\"not found\"}");

        // Pairing: the first phone that sends a key is remembered, and after that
        // only messages with the same key are shown. "Forget phone" in settings resets it.
        String key = r.header("x-pod-token");
        SharedPreferences p = prefs(this);
        String saved = p.getString("token", "");
        if (key.length() < 8) return new MiniHttp.Response(401, "{\"error\":\"missing key\"}");
        if (saved.length() == 0) p.edit().putString("token", key).apply();
        else if (!saved.equals(key)) return new MiniHttp.Response(403, "{\"error\":\"wrong key\"}");

        if (isState) {
            // Pod's live status from the phone app: {"state": "idle|listen|think|speak", "mood": "..."}
            try {
                JSONObject j = new JSONObject(r.body);
                OrbView.setPhoneState(j.optString("state", "idle"));
                OrbView.setMood(j.optString("mood", null));
            } catch (Exception e) {
                return new MiniHttp.Response(400, "{\"error\":\"bad state\"}");
            }
            return new MiniHttp.Response(200, "{\"ok\":true}");
        }

        final String title, text;
        try {
            JSONObject j = new JSONObject(r.body);
            title = j.optString("title", "Pod");
            text = j.optString("text", "");
            OrbView.setMood(j.optString("mood", null));   // optional: Pod's mood colors
        } catch (Exception e) {
            return new MiniHttp.Response(400, "{\"error\":\"bad message\"}");
        }
        main.post(new Runnable() { @Override public void run() { show(title, text); } });
        return new MiniHttp.Response(200, "{\"ok\":true}");
    }

    private void show(String title, String text) {
        lastTitle = title; lastText = text; lastAt = System.currentTimeMillis();
        History.add(this, title, text, lastAt);
        OrbView.burstAt = android.os.SystemClock.uptimeMillis();
        Speaker.get(this).say(title, text);
        if (MainActivity.visible) {
            sendBroadcast(new Intent(ACTION_MESSAGE).setPackage(getPackageName()));
            return;
        }
        if (!popup.show(title, text)) {
            // No pop-up permission: open the Pod screen instead.
            try {
                startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable ignored) { }
        }
    }

    private static boolean greeted = false;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        Trip.start(this);   // in case location was just allowed
        if (intent != null && intent.getBooleanExtra("greet", false) && !greeted) {
            greeted = true;
            // give the unit a moment to finish starting (audio, Bluetooth) before Pod speaks
            main.postDelayed(new Runnable() { @Override public void run() { greet(); } }, 10000);
        }
        return START_STICKY;
    }

    static boolean greetOn(Context c) { return prefs(c).getBoolean("greet", true); }

    /** Pod says hi when the truck starts. */
    private void greet() {
        if (!greetOn(this)) return;
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        String[] lines = h >= 4 && h < 12 ? new String[]{"Good morning. Have a good drive.", "Morning! Ready when you are.", "Morning. Let's get it."}
            : h < 17 ? new String[]{"Good afternoon. Let's roll.", "Hey, good to see you. Drive safe.", "Afternoon! Where we headed?"}
            : h < 22 ? new String[]{"Good evening. Drive safe.", "Evening. Take it easy out there.", "Hey. Let's get you home."}
            : new String[]{"Late one tonight. Take it easy out there.", "Hey, night owl. Drive safe.", "Late drive, huh? I'm here."};
        String line = lines[(int) (Math.random() * lines.length)];
        OrbView.burstAt = android.os.SystemClock.uptimeMillis();
        Speaker.get(this).sayAlways(line);
    }

    @Override public void onDestroy() {
        listening = false;
        http.stop();
        popup.hide();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
