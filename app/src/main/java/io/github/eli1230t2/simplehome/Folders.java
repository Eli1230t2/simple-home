package io.github.eli1230t2.simplehome;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Named groups of apps. One folder can be on the home screen, in the All apps list, or both. */
final class Folders {
    private static final String PREFIX = "folder:";
    static final int[] COLORS = {0xFF9C1FB0, 0xFF3E6FE0, 0xFF2E9E6B, 0xFFC2622D, 0xFFC0304A, 0xFF4A4F5C};
    static final String[] COLOR_NAMES = {"Purple", "Blue", "Green", "Orange", "Red", "Gray"};

    static final class Folder {
        final String id;
        String name = "Folder";
        int color = COLORS[1];
        boolean inAll = true;
        List<String> apps = new ArrayList<>();
        Folder(String id) { this.id = id; }
    }

    private Folders() {}

    static boolean is(String entry) { return entry.startsWith(PREFIX); }
    static String id(String entry) { return entry.substring(PREFIX.length()); }
    static String entry(Folder f) { return PREFIX + f.id; }

    static List<Folder> all(Context c) {
        List<Folder> out = new ArrayList<>();
        for (JSONObject o : Store.list(c, "folders")) {
            Folder f = new Folder(o.optString("id"));
            f.name = o.optString("name", f.name);
            f.color = o.optInt("color", f.color);
            f.inAll = o.optBoolean("inAll", true);
            JSONArray a = o.optJSONArray("apps");
            for (int i = 0; a != null && i < a.length(); i++) {
                String entry = Store.current(c, a.optString(i));
                if (!f.apps.contains(entry)) f.apps.add(entry);
            }
            out.add(f);
        }
        return out;
    }

    static Folder get(Context c, String id) {
        for (Folder f : all(c)) if (f.id.equals(id)) return f;
        return null;
    }

    private static void saveAll(Context c, List<Folder> folders) {
        List<String> before = Store.everything(c);
        List<JSONObject> out = new ArrayList<>();
        for (Folder f : folders)
            out.add(Store.object("id", f.id, "name", f.name, "color", f.color, "inAll", f.inAll,
                    "apps", new JSONArray(f.apps)));
        Store.saveList(c, "folders", out);
        Shortcuts.pin(c, before, Store.everything(c));
    }

    /** Saves a new or changed folder. */
    static void save(Context c, Folder f) {
        List<Folder> now = all(c);
        boolean found = false;
        for (int i = 0; i < now.size(); i++) if (now.get(i).id.equals(f.id)) { now.set(i, f); found = true; }
        if (!found) now.add(f);
        saveAll(c, now);
    }

    static boolean onHome(Context c, Folder f) { return Store.apps(c).contains(entry(f)); }

    /** Puts apps in a folder. If the folder is on the home screen, they move there from the page. */
    static void add(Context c, Folder f, List<String> entries) {
        for (String e : entries) if (!is(e) && !f.apps.contains(e)) f.apps.add(e);
        save(c, f);
        if (onHome(c, f)) tidyHome(c, f);
    }

    /** Takes a folder's apps off the page itself, since the folder there already holds them. */
    private static void tidyHome(Context c, Folder f) {
        List<String> home = Store.apps(c);
        if (home.removeAll(f.apps)) Store.saveApps(c, home);
    }

    static void setOnHome(Context c, Folder f, boolean on) {
        List<String> home = Store.apps(c);
        home.remove(entry(f));
        if (on) home.add(entry(f));
        Store.saveApps(c, home);
        if (on) tidyHome(c, f);
    }

    /** Makes a folder. From the home screen, it takes the place of the first app in it. */
    static Folder create(Context c, String name, List<String> entries, boolean fromHome) {
        Folder f = new Folder(Long.toString(System.currentTimeMillis(), 36));
        f.name = name;
        f.color = COLORS[all(c).size() % COLORS.length];
        for (String e : entries) if (!is(e)) f.apps.add(e);
        save(c, f);
        if (fromHome) {
            List<String> home = Store.apps(c);
            int at = home.size();
            for (String e : f.apps) if (home.contains(e)) at = Math.min(at, home.indexOf(e));
            home.add(at, entry(f));
            Store.saveApps(c, home);
            tidyHome(c, f);
        }
        return f;
    }

    /** Deletes a folder. Its apps go back on the home screen if the folder was there. */
    static void delete(Context c, Folder f) {
        List<String> home = Store.apps(c);
        int at = home.indexOf(entry(f));
        if (at >= 0) {
            home.remove(at);
            for (String e : f.apps) if (!home.contains(e)) home.add(Math.min(at++, home.size()), e);
            Store.saveApps(c, home);
        }
        List<Folder> now = all(c);
        now.removeIf(x -> x.id.equals(f.id));
        saveAll(c, now);
    }

    static void takeOut(Context c, Folder f, String entry, boolean backToHome) {
        if (backToHome) {
            List<String> home = Store.apps(c);
            int at = home.indexOf(entry(f));
            if (!home.contains(entry)) home.add(at < 0 ? home.size() : at + 1, entry);
            Store.saveApps(c, home);
        }
        f.apps.remove(entry);
        save(c, f);
    }
}
