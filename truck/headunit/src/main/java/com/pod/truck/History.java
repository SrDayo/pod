package com.pod.truck;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Pod's recent messages, newest first. Kept across restarts. */
final class History {
    static final int MAX = 30;

    static final class Item {
        final String title, text; final long at;
        Item(String title, String text, long at) { this.title = title; this.text = text; this.at = at; }
    }

    private History() { }

    private static SharedPreferences prefs(Context c) { return PodService.prefs(c); }

    static synchronized List<Item> all(Context c) {
        List<Item> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("history", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Item(o.optString("title"), o.optString("text"), o.optLong("at")));
            }
        } catch (Exception ignored) { }
        return out;
    }

    static Item latest(Context c) {
        List<Item> all = all(c);
        return all.isEmpty() ? null : all.get(0);
    }

    static synchronized void add(Context c, String title, String text, long at) {
        try {
            JSONArray old = new JSONArray(prefs(c).getString("history", "[]"));
            JSONArray a = new JSONArray();
            a.put(new JSONObject().put("title", title).put("text", text).put("at", at));
            for (int i = 0; i < old.length() && a.length() < MAX; i++) a.put(old.get(i));
            prefs(c).edit().putString("history", a.toString()).apply();
        } catch (Exception ignored) { }
    }

    static synchronized void clear(Context c) { prefs(c).edit().remove("history").apply(); }
}
