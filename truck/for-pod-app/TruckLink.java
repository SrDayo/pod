package com.pod.truck;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.RouteInfo;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.Charset;

/**
 * To be moved into the Pod phone app: whenever the app gets a message from Pod,
 * it calls send(title, text, key) to show it on the truck's head unit.
 *
 * A private Wi-Fi connection from this phone to the head unit's hotspot.
 * Only this app uses it: the rest of the phone stays on mobile data,
 * so Maps, music and the web keep working.
 */
final class TruckLink {
    static final int TRUCK_PORT = 8787;
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final long IDLE_RELEASE_MS = 30 * 60 * 1000;

    private final Context ctx;
    private final ConnectivityManager cm;
    private final Handler handler;
    private final Object lock = new Object();
    private ConnectivityManager.NetworkCallback callback;
    private Network network;
    private InetAddress truckIp;
    private long availableAt;
    private volatile String state = "Not connected";
    private final Runnable idleRelease = new Runnable() { @Override public void run() { release("Disconnected (idle)"); } };

    private final String ssid, pass;

    /** ssid and pass: the head unit's Wi-Fi hotspot name and password. */
    TruckLink(Context ctx, String ssid, String pass) {
        this.ssid = ssid == null ? "" : ssid;
        this.pass = pass == null ? "" : pass;
        this.ctx = ctx.getApplicationContext();
        this.cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        HandlerThread t = new HandlerThread("truck-link");
        t.start();
        this.handler = new Handler(t.getLooper());
    }

    String state() { return state; }

    private void request(int timeoutMs) {
        if (ssid.length() == 0) { state = "Truck Wi-Fi not set up"; return; }
        WifiNetworkSpecifier.Builder spec = new WifiNetworkSpecifier.Builder().setSsid(ssid);
        if (pass.length() > 0) spec.setWpa2Passphrase(pass);
        NetworkRequest req = new NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(spec.build())
            .build();
        callback = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network n) {
                synchronized (lock) { network = n; truckIp = null; availableAt = System.currentTimeMillis(); state = "Connected to truck"; lock.notifyAll(); }
            }
            @Override public void onLinkPropertiesChanged(Network n, LinkProperties lp) {
                synchronized (lock) { InetAddress ip = findTruckIp(lp); if (ip != null) truckIp = ip; lock.notifyAll(); }
            }
            @Override public void onLost(Network n) { release("Truck out of range"); }
            @Override public void onUnavailable() { release("Truck not found"); }
        };
        state = "Looking for truck…";
        cm.requestNetwork(req, callback, handler, timeoutMs);
    }

    private static InetAddress findTruckIp(LinkProperties lp) {
        if (lp == null) return null;
        if (Build.VERSION.SDK_INT >= 30) {
            Inet4Address dhcp = lp.getDhcpServerAddress();
            if (dhcp != null && !dhcp.isAnyLocalAddress()) return dhcp;
        }
        for (RouteInfo r : lp.getRoutes()) {
            InetAddress g = r.getGateway();
            if (g instanceof Inet4Address && !g.isAnyLocalAddress()) return g;
        }
        return null;
    }

    private void release(String why) {
        synchronized (lock) {
            if (callback != null) { try { cm.unregisterNetworkCallback(callback); } catch (Exception ignored) { } }
            callback = null; network = null; truckIp = null;
            state = why;
            lock.notifyAll();
        }
    }

    /** Connects if needed. The first time, Android asks you to approve the truck once. */
    boolean connect(long waitMs) {
        long end = System.currentTimeMillis() + waitMs;
        synchronized (lock) {
            if (network == null && callback == null) request((int) waitMs);
            while ((network == null || truckIp == null) && callback != null) {
                long left = end - System.currentTimeMillis();
                if (left <= 0) break;
                if (network != null && truckIp == null) truckIp = findTruckIp(cm.getLinkProperties(network));
                // Android hotspots usually sit at 192.168.43.1 if the address isn't announced.
                if (network != null && truckIp == null && System.currentTimeMillis() - availableAt > 3000) {
                    try { truckIp = InetAddress.getByName("192.168.43.1"); } catch (Exception ignored) { }
                }
                try { lock.wait(Math.min(left, 500)); } catch (InterruptedException e) { return false; }
            }
            return network != null && truckIp != null;
        }
    }

    /** Sends one message to the head unit. Returns null if it got there, or why it didn't. */
    String send(String title, String text, String key) {
        try {
            JSONObject j = new JSONObject();
            j.put("title", title);
            j.put("text", text);
            return post("/notify", j, key, 35000);
        } catch (Exception e) { return e.getMessage(); }
    }

    /**
     * Pod's live status, so the truck orb does what the phone orb does.
     * state: "idle", "listen", "think" or "speak"; mood: Pod's mood name, or null.
     * Send it whenever it changes (and every ~20 s while not idle: the truck falls back to idle after 30 s of quiet).
     * Doesn't wait long for the truck: if it isn't connected, the update is just skipped.
     */
    String sendState(String podState, String mood, String key) {
        try {
            JSONObject j = new JSONObject();
            j.put("state", podState);
            if (mood != null) j.put("mood", mood);
            return post("/state", j, key, 2000);
        } catch (Exception e) { return e.getMessage(); }
    }

    private String post(String path, JSONObject j, String key, long waitMs) {
        if (!connect(waitMs)) return state;
        Network n; InetAddress ip;
        synchronized (lock) { n = network; ip = truckIp; }
        if (n == null || ip == null) return state;
        handler.removeCallbacks(idleRelease);
        handler.postDelayed(idleRelease, IDLE_RELEASE_MS);
        Socket s = null;
        try {
            byte[] body = j.toString().getBytes(UTF8);
            s = n.getSocketFactory().createSocket();
            s.connect(new InetSocketAddress(ip, TRUCK_PORT), 5000);
            s.setSoTimeout(8000);
            OutputStream out = s.getOutputStream();
            out.write(("POST " + path + " HTTP/1.1\r\nHost: " + ip.getHostAddress() + "\r\nContent-Type: application/json\r\n"
                + "X-Pod-Token: " + key + "\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n").getBytes(UTF8));
            out.write(body);
            out.flush();
            String status = new BufferedReader(new InputStreamReader(s.getInputStream(), UTF8)).readLine();
            if (status != null && status.contains(" 200")) { state = "Connected to truck"; return null; }
            if (status != null && status.contains(" 403")) return "The truck is paired with a different key. Tap 'Forget paired phone' on the truck.";
            return "Truck answered: " + status;
        } catch (Exception e) {
            return "Couldn't reach the Pod app on the truck (" + e.getMessage() + "). Is it installed and running?";
        } finally {
            try { if (s != null) s.close(); } catch (Exception ignored) { }
        }
    }

    void close() { release("Stopped"); handler.getLooper().quitSafely(); }
}
