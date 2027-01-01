package io.github.eli1230t2.simplehome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/** Hears how an update went. Background updates never put a prompt on the screen. */
public class InstallResult extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        boolean watching = i.getBooleanExtra("watching", false);
        String note = null;
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (watching && ask != null) {
                c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else {
                int id = i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1);
                try {
                    c.getPackageManager().getPackageInstaller().abandonSession(id);
                } catch (RuntimeException ignored) { }
                note = "An update is waiting. Tap to install it.";
            }
        } else if (status != PackageInstaller.STATUS_SUCCESS) {
            note = "The last update did not install: "
                    + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            if (watching) Toast.makeText(c, note, Toast.LENGTH_LONG).show();
        }
        Store.prefs(c).edit().putString("updateNote", note).apply();
    }
}
