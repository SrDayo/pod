package com.pod.truck;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import org.json.JSONObject;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.security.SecureRandom;
import java.util.Collections;

/**
 * Pod Link: waits for Pod (on your PC, through Tailscale) and passes each
 * message on to the Pod app on the truck's head unit.
 */
public class LinkService extends Service {
    static final int PORT = 8787;
    static volatile LinkService running;
    static volatile String lastResult = "";

    private final MiniHttp http = new MiniHttp();
    private TruckLink link;
    private String problem = "";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("pod", MODE_PRIVATE); }

    /** The key Pod must send. Made once, on first run. */
    static String key(Context c) {
        SharedPreferences p = prefs(c);
        String k = p.getString("key", "");
        if (k.length() == 0) {
            String abc = "abcdefghjkmnpqrstuvwxyz23456789";
            SecureRandom r = new SecureRandom();
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 20; i++) b.append(abc.charAt(r.nextInt(abc.length())));
            k = b.toString();
            p.edit().putString("key", k).apply();
        }
        return k;
    }

    /** This phone's Tailscale address (100.x.y.z), if Tailscale is on. */
    static String tailscaleIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof Inet4Address)) continue;
                    byte[] b = a.getAddress();
                    int first = b[0] & 0xff, second = b[1] & 0xff;
                    if (first == 100 && second >= 64 && second <= 127) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    static void start(Context c) {
        try { c.startForegroundService(new Intent(c, LinkService.class)); } catch (Exception ignored) { }
    }

    String status() {
        if (problem.length() > 0) return problem;
        return "Truck: " + link.state();
    }

    TruckLink link() { return link; }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("link", "Pod Link", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "link")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Pod Link")
            .setContentText("Passing Pod's messages to your truck")
            .setOngoing(true)
            .build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        else startForeground(1, n);

        link = new TruckLink(this);
        try {
            http.start(PORT, new MiniHttp.Handler() {
                @Override public MiniHttp.Response handle(MiniHttp.Request r) { return onRequest(r); }
            });
        } catch (Exception e) {
            problem = "Couldn't start listening: " + e.getMessage();
        }
        running = this;
    }

    private MiniHttp.Response onRequest(MiniHttp.Request r) {
        String given = r.header("x-pod-token");
        if (given.length() == 0 && r.header("authorization").startsWith("Bearer "))
            given = r.header("authorization").substring(7).trim();
        if (!key(this).equals(given)) return new MiniHttp.Response(403, "{\"error\":\"wrong key\"}");

        try {
            if (r.path.startsWith("/ping")) {
                return new MiniHttp.Response(200, new JSONObject().put("ok", true).put("truck", link.state()).toString());
            }
            if ("POST".equals(r.method) && r.path.startsWith("/notify")) {
                JSONObject j = new JSONObject(r.body);
                String err = link.send(j.optString("title", "Pod"), j.optString("text", ""), key(this));
                lastResult = err == null ? "Last message delivered" : "Last message not delivered: " + err;
                JSONObject out = new JSONObject().put("delivered", err == null);
                if (err != null) out.put("reason", err);
                return new MiniHttp.Response(err == null ? 200 : 503, out.toString());
            }
        } catch (Exception e) {
            return new MiniHttp.Response(400, "{\"error\":\"bad message\"}");
        }
        return new MiniHttp.Response(404, "{\"error\":\"not found\"}");
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }

    @Override public void onDestroy() {
        running = null;
        http.stop();
        link.close();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
