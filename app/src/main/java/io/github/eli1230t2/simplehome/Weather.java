package io.github.eli1230t2.simplehome;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.Locale;

/** Current weather from open-meteo.com for the town typed in settings. No location permission. */
final class Weather {
    private static final long FRESH = 30 * 60_000L, TOO_OLD = 3 * 60 * 60_000L;
    private Weather() {}

    /** What to show now; empty when there is no town or the reading is too old to trust. */
    static String latest(Context c) {
        SharedPreferences p = Store.prefs(c);
        boolean old = System.currentTimeMillis() - p.getLong("weatherAt", 0) > TOO_OLD;
        return old ? "" : p.getString("weather", "");
    }

    static void refresh(Context c, Runnable done) {
        SharedPreferences p = Store.prefs(c);
        if (!p.contains("lat") || System.currentTimeMillis() - p.getLong("weatherAt", 0) < FRESH) return;
        int unit = p.getInt("unit", 0);
        boolean us = unit == 0 ? "US".equals(Locale.getDefault().getCountry()) : unit == 1;
        String url = "https://api.open-meteo.com/v1/forecast?latitude=" + p.getString("lat", "")
                + "&longitude=" + p.getString("lon", "") + "&current=temperature_2m,weather_code"
                + (us ? "&temperature_unit=fahrenheit" : "");
        new Thread(() -> {
            try {
                JSONObject now = new JSONObject(Net.text(url)).getJSONObject("current");
                String text = Math.round(now.getDouble("temperature_2m")) + "\u00B0  "
                        + words(now.getInt("weather_code"));
                p.edit().putString("weather", text)
                        .putLong("weatherAt", System.currentTimeMillis()).apply();
                done.run();
            } catch (Exception ignored) { } // Offline: keep the last reading until it is too old.
        }).start();
    }

    /** Looks up a town or ZIP code. Returns its full name, or null if nothing matched. */
    static String setTown(Context c, String town) throws Exception {
        JSONArray found = new JSONObject(Net.text(
                "https://geocoding-api.open-meteo.com/v1/search?count=1&name="
                        + URLEncoder.encode(town, "UTF-8"))).optJSONArray("results");
        if (found == null || found.length() == 0) return null;
        JSONObject t = found.getJSONObject(0);
        String region = t.optString("admin1", t.optString("country"));
        String name = t.getString("name") + (region.isEmpty() ? "" : ", " + region);
        Store.prefs(c).edit().putString("town", name)
                .putString("lat", String.valueOf(t.getDouble("latitude")))
                .putString("lon", String.valueOf(t.getDouble("longitude")))
                .remove("weather").remove("weatherAt").apply();
        return name;
    }

    private static String words(int code) {
        if (code == 0) return "Clear";
        if (code <= 2) return "Partly cloudy";
        if (code == 3) return "Cloudy";
        if (code <= 48) return "Foggy";
        if (code <= 55) return "Drizzle";
        if (code == 56 || code == 57 || code == 66 || code == 67) return "Freezing rain";
        if (code <= 65) return "Rain";
        if (code <= 77) return "Snow";
        if (code <= 82) return "Rain showers";
        if (code <= 86) return "Snow showers";
        return "Thunderstorms";
    }
}
