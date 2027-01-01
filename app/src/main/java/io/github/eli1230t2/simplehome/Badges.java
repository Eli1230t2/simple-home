package io.github.eli1230t2.simplehome;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.HashMap;
import java.util.Map;

/** Counts waiting notifications for each app. It never reads what they say. */
public class Badges extends NotificationListenerService {
    private static volatile Map<String, Integer> counts = new HashMap<>();
    static volatile Runnable onChange;

    static int count(String pkg) {
        Integer n = counts.get(pkg);
        return n == null ? 0 : n;
    }

    @Override public void onListenerConnected() { recount(); }
    @Override public void onListenerDisconnected() { publish(new HashMap<>()); }
    @Override public void onNotificationPosted(StatusBarNotification n) { recount(); }
    @Override public void onNotificationRemoved(StatusBarNotification n) { recount(); }

    private void recount() {
        Map<String, Integer> next = new HashMap<>();
        try {
            for (StatusBarNotification s : getActiveNotifications()) {
                Notification n = s.getNotification();
                boolean summary = (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0;
                if (summary || !s.isClearable()) continue;
                next.merge(s.getPackageName(), 1, Integer::sum);
            }
        } catch (RuntimeException e) {
            return;
        }
        publish(next);
    }

    private static void publish(Map<String, Integer> next) {
        if (next.equals(counts)) return;
        counts = next;
        Runnable r = onChange;
        if (r != null) r.run();
    }
}
