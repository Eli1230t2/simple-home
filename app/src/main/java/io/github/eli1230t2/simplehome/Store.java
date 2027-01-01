package io.github.eli1230t2.simplehome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.provider.AlarmClock;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.provider.Telephony;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Everything the home screen remembers. */
final class Store {
    private Store() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("home", Context.MODE_PRIVATE);
    }

    /** The parts of the page, top to bottom. */
    static List<String> sections(Context c) {
        List<String> all = new ArrayList<>(List.of("clock", "widgets", "people", "apps"));
        List<String> out = new ArrayList<>();
        for (String s : prefs(c).getString("sections", "").split(","))
            if (all.remove(s)) out.add(s);
        out.addAll(all);
        return out;
    }

    // ---- apps: flattened component names, in order ----

    static List<String> apps(Context c) {
        String saved = prefs(c).getString("apps", null);
        if (saved == null) {
            List<String> first = defaultApps(c);
            saveApps(c, first);
            return first;
        }
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(saved);
            for (int i = 0; i < a.length(); i++) {
                String entry = current(c, a.getString(i));
                if (!out.contains(entry)) out.add(entry);
            }
        } catch (JSONException ignored) { }
        return out;
    }

    /** Some apps swap their icon by switching to another launcher entry. Follow them. */
    static String current(Context c, String entry) {
        ComponentName was = Shortcuts.is(entry) ? null : component(entry);
        if (was == null) return entry;
        PackageManager pm = c.getPackageManager();
        try {
            pm.getActivityInfo(was, 0);
            return entry;
        } catch (PackageManager.NameNotFoundException e) {
            Intent launch = pm.getLaunchIntentForPackage(was.getPackageName());
            return launch == null || launch.getComponent() == null ? entry : launch.getComponent().flattenToString();
        }
    }

    // ---- packages left out of the All apps list ----

    static Set<String> hidden(Context c) {
        return new HashSet<>(prefs(c).getStringSet("hidden", new HashSet<>()));
    }

    static void setHidden(Context c, String pkg, boolean hide) {
        Set<String> now = hidden(c);
        if (hide) now.add(pkg); else now.remove(pkg);
        prefs(c).edit().putStringSet("hidden", now).apply();
    }

    /** What is on the page and in every folder. */
    static List<String> everything(Context c) {
        List<String> out = prefs(c).contains("apps") ? apps(c) : new ArrayList<>();
        for (Folders.Folder f : Folders.all(c)) out.addAll(f.apps);
        return out;
    }

    static void saveApps(Context c, List<String> apps) {
        List<String> before = everything(c);
        prefs(c).edit().putString("apps", new JSONArray(apps).toString()).apply();
        Shortcuts.pin(c, before, everything(c));
    }

    private static List<String> defaultApps(Context c) {
        PackageManager pm = c.getPackageManager();
        Set<String> out = new LinkedHashSet<>();
        add(out, pm, new Intent(Intent.ACTION_DIAL));
        addPackage(out, pm, Telephony.Sms.getDefaultSmsPackage(c));
        if (!addPackage(out, pm, "com.samsung.android.app.contacts")
                && !add(out, pm, category(Intent.CATEGORY_APP_CONTACTS)))
            add(out, pm, new Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI));
        add(out, pm, new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
        if (!addPackage(out, pm, "com.sec.android.gallery3d"))
            add(out, pm, category(Intent.CATEGORY_APP_GALLERY));
        add(out, pm, new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                .addCategory(Intent.CATEGORY_BROWSABLE));
        add(out, pm, new Intent(AlarmClock.ACTION_SHOW_ALARMS));
        if (!addPackage(out, pm, "com.samsung.android.calendar"))
            add(out, pm, category(Intent.CATEGORY_APP_CALENDAR));
        if (!addPackage(out, pm, "com.sec.android.app.popupcalculator"))
            add(out, pm, category(Intent.CATEGORY_APP_CALCULATOR));
        add(out, pm, category(Intent.CATEGORY_APP_MARKET));
        add(out, pm, new Intent(Settings.ACTION_SETTINGS));
        return new ArrayList<>(out);
    }

    private static Intent category(String cat) {
        return Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, cat);
    }

    private static boolean add(Set<String> out, PackageManager pm, Intent i) {
        ResolveInfo r = pm.resolveActivity(i, 0);
        if (r != null && addPackage(out, pm, r.activityInfo.packageName)) return true;
        // Several apps can do this and none is the default: take the first.
        for (ResolveInfo each : pm.queryIntentActivities(i, 0))
            if (addPackage(out, pm, each.activityInfo.packageName)) return true;
        return false;
    }

    private static boolean addPackage(Set<String> out, PackageManager pm, String pkg) {
        Intent launch = pkg == null ? null : pm.getLaunchIntentForPackage(pkg);
        if (launch == null || launch.getComponent() == null) return false;
        out.add(launch.getComponent().flattenToString());
        return true;
    }

    static ComponentName component(String flat) {
        return ComponentName.unflattenFromString(flat);
    }

    // ---- people {name, number} and widgets {id, cols, rows} ----

    static List<JSONObject> list(Context c, String key) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getJSONObject(i));
        } catch (JSONException ignored) { }
        return out;
    }

    static void saveList(Context c, String key, List<JSONObject> items) {
        prefs(c).edit().putString(key, new JSONArray(items).toString()).apply();
    }

    static JSONObject object(Object... pairs) {
        JSONObject o = new JSONObject();
        try {
            for (int i = 0; i < pairs.length; i += 2) o.put((String) pairs[i], pairs[i + 1]);
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
        return o;
    }
}
