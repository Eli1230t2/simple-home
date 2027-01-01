package io.github.eli1230t2.simplehome;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Process;

/** What an item on the page is called, looks like and does: an app, a shortcut or a folder. */
final class Entries {
    private Entries() {}

    static String pkg(String entry) {
        if (Folders.is(entry)) return "";
        if (Shortcuts.is(entry)) return Shortcuts.pkg(entry);
        ComponentName c = Store.component(entry);
        return c == null ? "" : c.getPackageName();
    }

    static boolean exists(Context c, String entry) {
        if (Folders.is(entry)) return Folders.get(c, Folders.id(entry)) != null;
        if (Shortcuts.is(entry)) return Shortcuts.find(c, entry) != null;
        ComponentName app = Store.component(entry);
        return app != null && c.getSystemService(LauncherApps.class).isActivityEnabled(app, Process.myUserHandle());
    }

    static String name(Context c, String entry) {
        if (Folders.is(entry)) {
            Folders.Folder f = Folders.get(c, Folders.id(entry));
            return f == null ? "(removed folder)" : f.name;
        }
        if (Shortcuts.is(entry)) {
            ShortcutInfo s = Shortcuts.find(c, entry);
            return s == null ? "(removed shortcut)" : Shortcuts.label(s);
        }
        try {
            PackageManager pm = c.getPackageManager();
            return pm.getActivityInfo(Store.component(entry), 0).loadLabel(pm).toString();
        } catch (PackageManager.NameNotFoundException | RuntimeException e) { return "(removed app)"; }
    }

    static Drawable icon(Context c, String entry) {
        if (Folders.is(entry)) {
            Folders.Folder f = Folders.get(c, Folders.id(entry));
            return f == null ? null : folderIcon(c, f);
        }
        if (Shortcuts.is(entry)) {
            ShortcutInfo s = Shortcuts.find(c, entry);
            return s == null ? null : Shortcuts.icon(c, s);
        }
        try {
            return c.getPackageManager().getActivityIcon(Store.component(entry));
        } catch (PackageManager.NameNotFoundException | RuntimeException e) { return null; }
    }

    /** Small pictures of the first nine apps on the folder's color. */
    static Drawable folderIcon(Context c, Folders.Folder f) {
        int size = Math.round(76 * c.getResources().getDisplayMetrics().density);
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(f.color);
        canvas.drawRoundRect(0, 0, size, size, size * 0.32f, size * 0.32f, paint);
        int across = f.apps.size() <= 4 ? 2 : 3, shown = 0;
        float edge = size * 0.15f, gap = size * 0.05f;
        float cell = (size - 2 * edge - (across - 1) * gap) / across;
        for (String e : f.apps) {
            if (shown == across * across) break;
            Drawable d = icon(c, e);
            if (d == null) continue;
            float x = edge + (shown % across) * (cell + gap), y = edge + (shown / across) * (cell + gap);
            d.setBounds(Math.round(x), Math.round(y), Math.round(x + cell), Math.round(y + cell));
            d.draw(canvas);
            shown++;
        }
        return new BitmapDrawable(c.getResources(), out);
    }

    static int badges(Context c, String entry) {
        if (Shortcuts.is(entry)) return 0;
        if (!Folders.is(entry)) return Badges.count(pkg(entry));
        Folders.Folder f = Folders.get(c, Folders.id(entry));
        int sum = 0;
        if (f != null) for (String e : f.apps) sum += badges(c, e);
        return sum;
    }

    static void open(Context c, String entry) {
        if (Shortcuts.is(entry)) Shortcuts.start(c, entry);
        else c.getSystemService(LauncherApps.class)
                .startMainActivity(Store.component(entry), Process.myUserHandle(), null, null);
    }
}
