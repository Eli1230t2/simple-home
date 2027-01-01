package io.github.eli1230t2.simplehome;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.PowerManager;

/** Looks for updates in the background and, unless told otherwise, installs them while the screen is off. */
public class UpdateJob extends JobService {
    private static final int ID = 1;

    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (!Store.prefs(c).getBoolean("autoUpdate", true)) { js.cancel(ID); return; }
        long every = Store.prefs(c).getInt("updateHours", 12) * 60 * 60_000L;
        JobInfo now = js.getPendingJob(ID);
        if (now != null && now.getIntervalMillis() == every) return;
        js.schedule(new JobInfo.Builder(ID, new ComponentName(c, UpdateJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(every)
                .setPersisted(true).build());
    }

    @Override public boolean onStartJob(JobParameters p) {
        new Thread(() -> {
            boolean retry = false;
            try {
                Updater.Release r = Updater.check(this);
                if (r != null) {
                    // Replacing the home screen restarts it, so wait until nobody is looking.
                    if (Store.prefs(this).getBoolean("updateQuiet", true)
                            && getSystemService(PowerManager.class).isInteractive()) retry = true;
                    else Updater.install(this, r, false);
                }
            } catch (Exception e) {
                retry = true;
            }
            jobFinished(p, retry);
        }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return true; }
}
