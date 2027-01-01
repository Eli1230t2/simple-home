package io.github.eli1230t2.simplehome;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.os.UserHandle;
import android.text.TextUtils;
import android.util.SizeF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** The home screen: one page that scrolls up and down. */
public class HomeActivity extends Activity {
    static final int HOST_ID = 1;
    private static final int WIDGET_ROW_DP = 96;
    private static final int[] PEOPLE_COLORS =
            {0xFF3E6FE0, 0xFF2E9E6B, 0xFFC2622D, 0xFF8A56C9, 0xFFC0426B, 0xFF2A8C9E};

    private AppWidgetHost host;
    private LauncherApps launcherApps;
    private ScrollView scroll;
    private LinearLayout page;
    private TextView weather;
    private String pendingCall;

    private final LauncherApps.Callback appChanges = new LauncherApps.Callback() {
        @Override public void onPackageRemoved(String p, UserHandle u) { build(); }
        @Override public void onPackageAdded(String p, UserHandle u) { build(); }
        @Override public void onPackageChanged(String p, UserHandle u) { build(); }
        @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { build(); }
        @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { build(); }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        host = new AppWidgetHost(getApplicationContext(), HOST_ID);
        launcherApps = getSystemService(LauncherApps.class);
        launcherApps.registerCallback(appChanges);

        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(page, new FrameLayout.LayoutParams(-1, -2));
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets b = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(b.left + dp(12), b.top, b.right + dp(12), b.bottom);
            return WindowInsets.CONSUMED;
        });
        getWindow().setDecorFitsSystemWindows(false);
        setContentView(scroll);
        UpdateJob.schedule(this);
    }

    @Override protected void onStart() {
        super.onStart();
        host.startListening();
        Badges.onChange = () -> runOnUiThread(this::build);
        build();
        refreshWeather();
    }

    @Override protected void onStop() {
        super.onStop();
        Badges.onChange = null;
        host.stopListening();
    }

    @Override protected void onDestroy() {
        launcherApps.unregisterCallback(appChanges);
        super.onDestroy();
    }

    /** The Home button brings the page back to the top. */
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (on("homeTop", true)) scroll.smoothScrollTo(0, 0);
    }

    /** Back does nothing here: there is nowhere to go back to. */
    @Override public void onBackPressed() { }

    // ---- page ----

    private void build() {
        page.removeAllViews();
        weather = null;
        scroll.setBackgroundColor(Color.argb(size("dim", 0) * 255 / 100, 0, 0, 0));
        setRequestedOrientation(on("rotate", false) ? ActivityInfo.SCREEN_ORIENTATION_USER
                : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        for (String section : Store.sections(this)) {
            switch (section) {
                case "clock": addClock(); break;
                case "widgets": addWidgets(); break;
                case "people": addPeople(); break;
                case "apps": addApps(); break;
            }
        }

        // Keeps the settings out of the way: below everything else, small and faint.
        View gap = new View(this);
        page.addView(gap, new LinearLayout.LayoutParams(-1, dp(48), 1));
        TextView settings = text("Home screen settings", 14, false);
        settings.setAlpha(on("faintLink", true) ? 0.65f : 1);
        settings.setGravity(Gravity.CENTER);
        settings.setPadding(0, dp(16), 0, dp(20));
        settings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        page.addView(settings, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addClock() {
        boolean showTime = on("clock", true), showDate = on("date", true), showWeather = on("weatherOn", true);
        if (!showTime && !showDate && !showWeather) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(0, dp(28), 0, dp(20));

        int hours = size("hours", 0);
        TextClock time = new TextClock(this);
        time.setFormat12Hour(hours == 24 ? "H:mm" : "h:mm");
        time.setFormat24Hour(hours == 12 ? "h:mm" : "H:mm");
        // dp, not sp: already large, and the phone's text size could push it off the screen.
        time.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size("clockSize", 84));
        style(time, false);
        time.setIncludeFontPadding(false);
        time.setGravity(Gravity.CENTER);
        if (showTime) box.addView(time);

        TextClock date = new TextClock(this);
        date.setFormat12Hour("EEEE, MMMM d");
        date.setFormat24Hour("EEEE, MMMM d");
        date.setTextSize(TypedValue.COMPLEX_UNIT_SP, size("dateSize", 19));
        style(date, true);
        date.setGravity(Gravity.CENTER);
        if (showDate) box.addView(date);

        if (showWeather) {
            weather = text("", size("weatherSize", 24), true);
            weather.setGravity(Gravity.CENTER);
            weather.setPadding(0, dp(8), 0, 0);
            box.addView(weather);
            showWeather();
        }
        page.addView(box, new LinearLayout.LayoutParams(-1, -2));
    }

    private void showWeather() {
        if (weather == null) return;
        String now = Weather.latest(this);
        weather.setText(now);
        weather.setVisibility(now.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void refreshWeather() {
        if (on("weatherOn", true))
            Weather.refresh(this, () -> runOnUiThread(this::showWeather));
    }

    private void addWidgets() {
        AppWidgetManager mgr = AppWidgetManager.getInstance(this);
        LinearLayout row = null;
        int used = 4, rowHeight = 0;
        int cell = (getResources().getDisplayMetrics().widthPixels - dp(24)) / 4;
        for (JSONObject w : Store.list(this, "widgets")) {
            int id = w.optInt("id"), cols = w.optInt("c", 4), rows = w.optInt("r", 1);
            AppWidgetProviderInfo info = mgr.getAppWidgetInfo(id);
            if (info == null) continue;
            if (row == null || used + cols > 4) {
                row = new LinearLayout(this);
                page.addView(row, new LinearLayout.LayoutParams(-1, -2));
                used = 0;
            }
            used += cols;
            AppWidgetHostView view = host.createView(getApplicationContext(), id, info);
            int height = dp(size("widgetRow", WIDGET_ROW_DP)) * rows;
            float density = getResources().getDisplayMetrics().density;
            List<SizeF> sizes = new ArrayList<>();
            sizes.add(new SizeF(cell * cols / density, height / density));
            view.updateAppWidgetSize(new Bundle(), sizes);
            row.addView(view, new LinearLayout.LayoutParams(cell * cols, height));
        }
    }

    private void addPeople() {
        List<JSONObject> people = Store.list(this, "people");
        for (int i = 0; i < people.size(); i++) {
            String name = people.get(i).optString("name"), number = people.get(i).optString("number");
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(10), dp(18), dp(10));
            GradientDrawable panel = new GradientDrawable();
            panel.setColor(Color.argb(size("panel", 35) * 255 / 100, 0, 0, 0));
            panel.setCornerRadius(dp(26));
            row.setBackground(panel);

            TextView initial = text(name.isEmpty() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1)), 22, true);
            initial.setShadowLayer(0, 0, 0, 0);
            initial.setGravity(Gravity.CENTER);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(PEOPLE_COLORS[i % PEOPLE_COLORS.length]);
            initial.setBackground(circle);
            row.addView(initial, new LinearLayout.LayoutParams(dp(52), dp(52)));

            TextView label = text(name, size("peopleSize", 24), true);
            label.setMaxLines(2);
            label.setPadding(dp(16), 0, dp(8), 0);
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(text("Call", 18, false));
            row.setContentDescription("Call " + name);
            row.setOnClickListener(v -> {
                buzz(v);
                askOrCall(name, number);
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.setMargins(dp(4), dp(5), dp(4), dp(5));
            page.addView(row, p);
        }
    }

    private void addApps() {
        int cols = Store.prefs(this).getInt("cols", 4);
        PackageManager pm = getPackageManager();
        LinearLayout row = null;
        int n = 0;
        for (String flat : Store.apps(this)) {
            ComponentName c = Store.component(flat);
            if (c == null || !launcherApps.isActivityEnabled(c, Process.myUserHandle())) continue;
            if (n % cols == 0) {
                row = new LinearLayout(this);
                row.setWeightSum(cols);
                page.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            try {
                row.addView(appTile(pm, c, cols), new LinearLayout.LayoutParams(0, -2, 1));
                n++;
            } catch (PackageManager.NameNotFoundException ignored) { }
        }
    }

    private View appTile(PackageManager pm, ComponentName c, int cols)
            throws PackageManager.NameNotFoundException {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(dp(2), dp(12), dp(2), dp(10));

        float cell = getResources().getDisplayMetrics().widthPixels / (float) cols - dp(24);
        int size = Math.min(dp(size("icon", cols == 3 ? 74 : 60)), (int) cell);
        FrameLayout frame = new FrameLayout(this);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(pm.getActivityIcon(c));
        frame.addView(icon, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        int count = on("badges", true) ? Badges.count(c.getPackageName()) : 0;
        if (count > 0) {
            TextView badge = new TextView(this);
            badge.setText(count > 99 ? "99+" : String.valueOf(count));
            badge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            badge.setTextColor(Color.WHITE);
            badge.setGravity(Gravity.CENTER);
            badge.setMinWidth(dp(24));
            badge.setPadding(dp(6), 0, dp(6), 0);
            GradientDrawable dot = new GradientDrawable();
            dot.setColor(0xFFE5452F);
            dot.setCornerRadius(dp(12));
            badge.setBackground(dot);
            frame.addView(badge, new FrameLayout.LayoutParams(-2, dp(24), Gravity.TOP | Gravity.END));
        }
        tile.addView(frame, new LinearLayout.LayoutParams(size + dp(12), size + dp(6)));

        CharSequence name = pm.getActivityInfo(c, 0).loadLabel(pm);
        int sp = size("labelSize", cols == 3 ? 16 : 13);
        TextView label = text(name, sp, false);
        label.setGravity(Gravity.CENTER);
        // Long names shrink to fit before they are cut off.
        label.setMaxLines(1);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setAutoSizeTextTypeUniformWithConfiguration(9, sp, 1,
                TypedValue.COMPLEX_UNIT_SP);
        float line = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp * 1.5f,
                getResources().getDisplayMetrics());
        LinearLayout.LayoutParams labelSize = new LinearLayout.LayoutParams(-1, Math.round(line));
        labelSize.topMargin = dp(4);
        if (on("labels", true)) tile.addView(label, labelSize);
        tile.setContentDescription(count > 0 ? name + ", " + count + " new" : name);
        tile.setOnClickListener(v -> {
            buzz(v);
            try {
                launcherApps.startMainActivity(c, Process.myUserHandle(), null, null);
            } catch (RuntimeException e) {
                Toast.makeText(this, "That app could not be opened", Toast.LENGTH_LONG).show();
            }
        });
        return tile;
    }

    // ---- calling ----

    private void askOrCall(String name, String number) {
        if (!Store.prefs(this).getBoolean("askCall", false)) { call(number); return; }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Call " + name + "?")
                .setPositiveButton("Call", (d, w) -> call(number))
                .setNegativeButton("No", null).show();
    }

    private void call(String number) {
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            pendingCall = number;
            requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, 1);
            return;
        }
        start(new Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null)));
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (pendingCall == null || results.length == 0) return;
        boolean ok = results[0] == PackageManager.PERMISSION_GRANTED;
        // Without permission, open the phone app with the number filled in.
        start(new Intent(ok ? Intent.ACTION_CALL : Intent.ACTION_DIAL,
                Uri.fromParts("tel", pendingCall, null)));
        pendingCall = null;
    }

    private void start(Intent i) {
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            Toast.makeText(this, "This phone could not start the call", Toast.LENGTH_LONG).show();
        }
    }

    // ---- small helpers ----

    private boolean on(String key, boolean normally) { return Store.prefs(this).getBoolean(key, normally); }

    private int size(String key, int normally) { return Store.prefs(this).getInt(key, normally); }

    private void buzz(View v) {
        if (on("buzz", true)) v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    private TextView text(CharSequence s, int sp, boolean medium) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        style(t, medium);
        return t;
    }

    private void style(TextView t, boolean medium) {
        boolean dark = on("darkText", false);
        t.setTextColor(dark ? 0xFF111111 : Color.WHITE);
        if (on("shadow", true)) t.setShadowLayer(dp(3), 0, dp(1), dark ? 0x99FFFFFF : 0x99000000);
        t.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
