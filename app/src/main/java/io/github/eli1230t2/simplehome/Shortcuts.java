package io.github.eli1230t2.simplehome;

import android.content.Context;
import android.content.pm.LauncherApps;
import android.content.pm.LauncherApps.ShortcutQuery;
import android.content.pm.ShortcutInfo;
import android.graphics.drawable.Drawable;
import android.os.Process;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shortcuts that apps offer, such as one page of an app. Saved in the apps list as
 * "shortcut:package/id". Android only shares them with the current home screen app.
 */
final class Shortcuts {
    private static final String PREFIX = "shortcut:";
    private static final int ANY = ShortcutQuery.FLAG_MATCH_DYNAMIC | ShortcutQuery.FLAG_MATCH_PINNED
            | ShortcutQuery.FLAG_MATCH_MANIFEST;

    private Shortcuts() {}

    static boolean is(String entry) { return entry.startsWith(PREFIX); }

    static String entry(ShortcutInfo s) { return PREFIX + s.getPackage() + "/" + s.getId(); }

    static String pkg(String entry) { return entry.substring(PREFIX.length(), entry.indexOf('/')); }

    private static String id(String entry) { return entry.substring(entry.indexOf('/') + 1); }

    static ShortcutInfo find(Context c, String entry) {
        List<ShortcutInfo> found = query(c, new ShortcutQuery().setPackage(pkg(entry))
                .setShortcutIds(Collections.singletonList(id(entry))));
        return found.isEmpty() || !found.get(0).isEnabled() ? null : found.get(0);
    }

    static List<ShortcutInfo> all(Context c) { return query(c, new ShortcutQuery()); }

    private static List<ShortcutInfo> query(Context c, ShortcutQuery q) {
        LauncherApps la = c.getSystemService(LauncherApps.class);
        try {
            if (!la.hasShortcutHostPermission()) return new ArrayList<>();
            List<ShortcutInfo> r = la.getShortcuts(q.setQueryFlags(ANY), Process.myUserHandle());
            return r == null ? new ArrayList<>() : new ArrayList<>(r);
        } catch (IllegalStateException | SecurityException e) {
            return new ArrayList<>();
        }
    }

    static String label(ShortcutInfo s) {
        CharSequence l = s.getShortLabel() != null ? s.getShortLabel() : s.getLongLabel();
        return l == null ? s.getId() : l.toString();
    }

    static Drawable icon(Context c, ShortcutInfo s) {
        Drawable d = null;
        try {
            d = c.getSystemService(LauncherApps.class).getShortcutIconDrawable(s, 640);
        } catch (RuntimeException ignored) { }
        if (d != null) return d;
        try {
            return c.getPackageManager().getApplicationIcon(s.getPackage());
        } catch (android.content.pm.PackageManager.NameNotFoundException e) { return null; }
    }

    static void start(Context c, String entry) {
        c.getSystemService(LauncherApps.class)
                .startShortcut(pkg(entry), id(entry), null, null, Process.myUserHandle());
    }

    /** Pinning keeps a shortcut working even if its app stops offering it. */
    static void pin(Context c, List<String> before, List<String> after) {
        Set<String> packages = new HashSet<>();
        for (String e : before) if (is(e)) packages.add(pkg(e));
        for (String e : after) if (is(e)) packages.add(pkg(e));
        for (String p : packages) {
            List<String> ids = new ArrayList<>();
            for (String e : after) if (is(e) && pkg(e).equals(p)) ids.add(id(e));
            try {
                c.getSystemService(LauncherApps.class).pinShortcuts(p, ids, Process.myUserHandle());
            } catch (IllegalStateException | SecurityException ignored) { }
        }
    }
}
