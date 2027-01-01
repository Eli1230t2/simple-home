package io.github.eli1230t2.simplehome;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;

/**
 * Updates this app from its GitHub releases.
 *
 * Android lets an app replace itself without a prompt (UPDATE_PACKAGES_WITHOUT_USER_ACTION).
 * Android also refuses any APK that is not signed with the same key as the installed one.
 */
final class Updater {
    private static final String LATEST =
            "https://api.github.com/repos/Eli1230t2/simple-home/releases/latest";

    static final class Release {
        final String version, url;
        Release(String version, String url) { this.version = version; this.url = url; }
    }

    private Updater() {}

    static String installed(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The newest release, or null when this version is current. */
    static Release check(Context c) throws Exception {
        JSONObject r = new JSONObject(Net.text(LATEST));
        String version = r.getString("tag_name").replaceFirst("^v", "");
        if (!newer(version, installed(c))) return null;
        JSONArray assets = r.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            if (a.getString("name").endsWith(".apk"))
                return new Release(version, a.getString("browser_download_url"));
        }
        return null;
    }

    static boolean newer(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? number(x[i]) : 0, q = i < y.length ? number(y[i]) : 0;
            if (p != q) return p > q;
        }
        return false;
    }

    private static int number(String s) {
        String digits = s.replaceAll("\\D.*$", "");
        return digits.isEmpty() ? 0 : Integer.parseInt(digits);
    }

    /** Downloads and installs. The app restarts on success; InstallResult hears about problems. */
    static void install(Context c, Release r, boolean userIsWatching) throws Exception {
        File apk = new File(c.getCacheDir(), "update.apk");
        try {
            try (OutputStream out = new FileOutputStream(apk)) { Net.copy(r.url, out); }
            PackageInfo info = c.getPackageManager().getPackageArchiveInfo(apk.getPath(), 0);
            if (info == null || !c.getPackageName().equals(info.packageName))
                throw new IOException("The download is not this app");

            PackageInstaller installer = c.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(c.getPackageName());
            params.setSize(apk.length());
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
            int id = installer.createSession(params);
            try (PackageInstaller.Session s = installer.openSession(id)) {
                try (InputStream in = Files.newInputStream(apk.toPath());
                     OutputStream out = s.openWrite("app", 0, apk.length())) {
                    in.transferTo(out);
                    s.fsync(out);
                }
                Intent result = new Intent(c, InstallResult.class).putExtra("watching", userIsWatching);
                // Mutable because the installer adds its result to this explicit, private intent.
                s.commit(PendingIntent.getBroadcast(c, id, result,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE).getIntentSender());
            }
        } finally {
            apk.delete();
        }
    }
}
