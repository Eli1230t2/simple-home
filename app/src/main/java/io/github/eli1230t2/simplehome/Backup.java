package io.github.eli1230t2.simplehome;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Saves the whole setup to a file and reads it back. Widgets belong to one phone, so they stay out. */
final class Backup {
    private static final List<String> SKIP = List.of("widgets", "weather", "weatherAt", "updateNote");
    private static final List<String> TEXT = List.of("apps", "people", "folders", "sections", "town", "lat", "lon");
    private static final List<String> NUMBERS = List.of("cols", "icon", "labelSize", "clockSize", "dateSize",
            "weatherSize", "hours", "unit", "peopleSize", "panel", "widgetRow", "dim", "updateHours",
            "folderCols", "folderIcon");

    private Backup() {}

    static void save(Context c, Uri file) throws Exception {
        JSONObject settings = new JSONObject();
        for (Map.Entry<String, ?> e : Store.prefs(c).getAll().entrySet()) {
            if (SKIP.contains(e.getKey())) continue;
            Object v = e.getValue();
            settings.put(e.getKey(), v instanceof Collection ? new JSONArray((Collection<?>) v) : v);
        }
        byte[] out = new JSONObject().put("simpleHome", 1).put("settings", settings)
                .toString(2).getBytes(StandardCharsets.UTF_8);
        try (OutputStream to = c.getContentResolver().openOutputStream(file, "wt")) {
            if (to == null) throw new IOException("no file");
            to.write(out);
        }
    }

    static void restore(Context c, Uri file) throws Exception {
        ByteArrayOutputStream read = new ByteArrayOutputStream();
        try (InputStream in = c.getContentResolver().openInputStream(file)) {
            if (in == null) throw new IOException("no file");
            in.transferTo(read);
        }
        JSONObject all = new JSONObject(new String(read.toByteArray(), StandardCharsets.UTF_8));
        if (all.optInt("simpleHome") != 1) throw new IOException("not a Simple Home file");
        JSONObject settings = all.getJSONObject("settings");

        List<String> before = Store.everything(c);
        SharedPreferences p = Store.prefs(c);
        SharedPreferences.Editor e = p.edit();
        for (String key : p.getAll().keySet()) if (!key.equals("widgets")) e.remove(key);
        // Each value must be the kind that setting uses, or the home screen could not start.
        for (Iterator<String> it = settings.keys(); it.hasNext(); ) {
            String key = it.next();
            Object v = settings.get(key);
            if (SKIP.contains(key)) continue;
            if (key.equals("hidden")) {
                if (!(v instanceof JSONArray)) continue;
                Set<String> set = new HashSet<>();
                for (int i = 0; i < ((JSONArray) v).length(); i++) set.add(((JSONArray) v).getString(i));
                e.putStringSet(key, set);
            } else if (TEXT.contains(key)) {
                if (v instanceof String) e.putString(key, (String) v);
            } else if (NUMBERS.contains(key)) {
                if (v instanceof Number) e.putInt(key, ((Number) v).intValue());
            } else if (v instanceof Boolean) {
                e.putBoolean(key, (Boolean) v);
            }
        }
        e.commit();
        Shortcuts.pin(c, before, Store.everything(c));
    }
}
