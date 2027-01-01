package io.github.eli1230t2.simplehome;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;


/** Settings for the home screen. Plain rows, one thing per row. */
public class SettingsActivity extends Activity {
    private static final int PICK_PERSON = 1, BIND_WIDGET = 2, SET_UP_WIDGET = 3, BE_HOME = 4;

    private LinearLayout page;
    private AppWidgetHost host;
    private int widgetId = -1;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) widgetId = state.getInt("widgetId", -1);
        host = new AppWidgetHost(getApplicationContext(), HomeActivity.HOST_ID);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        scroll.addView(page, new FrameLayout.LayoutParams(-1, -2));
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets b = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(b.left + dp(20), b.top, b.right + dp(20), b.bottom + dp(16));
            return WindowInsets.CONSUMED;
        });
        setContentView(scroll);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("widgetId", widgetId);
    }

    @Override protected void onResume() { super.onResume(); build(); }

    private void build() {
        SharedPreferences p = Store.prefs(this);
        page.removeAllViews();
        TextView title = new TextView(this);
        title.setText("Home screen settings");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        title.setPadding(0, dp(24), 0, dp(12));
        page.addView(title);

        RoleManager roles = getSystemService(RoleManager.class);
        boolean isHome = roles.isRoleHeld(RoleManager.ROLE_HOME);
        row(isHome ? "Change home screen app" : "Use this as the home screen",
                isHome ? "Simple Home is your home screen now" : "You can change back at any time", () -> {
            if (isHome) open(new Intent(Settings.ACTION_HOME_SETTINGS));
            else startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), BE_HOME);
        });

        header("Apps");
        row("Add or remove apps", "Choose what is on the page", this::chooseApps);
        row("Change the order of apps", "Move them up or down", this::orderApps);
        int cols = p.getInt("cols", 4);
        choice("Apps in each row", "cols", 4, new int[]{3, 4, 5}, "3", "4", "5");
        choice("Icon size", "icon", cols == 3 ? 74 : 60, new int[]{48, 60, 74, 90},
                "Small", "Medium", "Large", "Extra large");
        toggle("Show app names", "labels", true, null);
        choice("Size of app names", "labelSize", cols == 3 ? 16 : 13, new int[]{11, 13, 16, 19},
                "Small", "Medium", "Large", "Extra large");
        boolean badges = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners") != null
                && Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners")
                        .contains(getPackageName() + "/");
        toggle("Show a number for new messages and missed calls", "badges", true, null);
        row("Notification access for the numbers",
                badges ? "Allowed" : "Not allowed yet, so no numbers show. Only the count is used",
                () -> open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));

        header("People to call");
        row("Add a person", "Pick someone from your contacts", () -> {
            try {
                startActivityForResult(new Intent(Intent.ACTION_PICK,
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI), PICK_PERSON);
            } catch (ActivityNotFoundException e) { toast("No contacts app was found"); }
        });
        List<JSONObject> people = Store.list(this, "people");
        if (!people.isEmpty()) row("Change or remove people", names(people, o -> o.optString("name")), () ->
                arrange("People to call", people, o -> o.optString("name"), true,
                        () -> Store.saveList(this, "people", people), null));
        toggle("Ask before calling", "askCall", false, null);
        choice("Size of names", "peopleSize", 24, new int[]{20, 24, 30, 36},
                "Small", "Medium", "Large", "Extra large");
        choice("Box behind names", "panel", 35, new int[]{0, 20, 35, 60}, "None", "Light", "Medium", "Dark");

        header("Time and weather");
        toggle("Show the time", "clock", true, null);
        choice("Size of the time", "clockSize", 84, new int[]{60, 84, 104, 120},
                "Small", "Medium", "Large", "Extra large");
        choice("Clock style", "hours", 0, new int[]{0, 12, 24}, "Same as the phone", "12-hour", "24-hour");
        toggle("Show the date", "date", true, null);
        choice("Size of the date", "dateSize", 19, new int[]{16, 19, 24}, "Small", "Medium", "Large");
        toggle("Show the weather", "weatherOn", true, null);
        row("Town for the weather", p.getString("town", "Not set yet"), this::chooseTown);
        choice("Size of the weather", "weatherSize", 24, new int[]{18, 24, 30}, "Small", "Medium", "Large");
        choice("Temperature", "unit", 0, new int[]{0, 1, 2}, "Automatic", "Fahrenheit", "Celsius");

        header("Widgets");
        row("Add a widget", "For example a remote or a light button", this::chooseWidget);
        List<JSONObject> widgets = Store.list(this, "widgets");
        if (!widgets.isEmpty()) row("Change or remove widgets", names(widgets, this::widgetName), () ->
                arrange("Widgets", widgets, this::widgetName, true,
                        () -> Store.saveList(this, "widgets", widgets), this::resizeWidget));

        choice("Height of each widget row", "widgetRow", 96, new int[]{80, 96, 120}, "Short", "Medium", "Tall");

        header("The page");
        row("Order of the page", "Move the time, widgets, people and apps", this::orderPage);
        row("Change the wallpaper", "Pick a picture", () -> open(new Intent(Intent.ACTION_SET_WALLPAPER)));
        choice("Darken the wallpaper", "dim", 0, new int[]{0, 20, 40, 60}, "No", "A little", "More", "A lot");
        toggle("Dark text, for light wallpapers", "darkText", false, null);
        toggle("Shadow behind text", "shadow", true, null);
        toggle("Turn sideways with the phone", "rotate", false, null);
        toggle("Home button goes to the top of the page", "homeTop", true, null);
        toggle("Small buzz when tapping", "buzz", true, null);
        toggle("Keep the settings link faint", "faintLink", true, null);

        header("Updates");
        toggle("Update automatically", "autoUpdate", true, () -> UpdateJob.schedule(this));
        toggle("Only update while the screen is off", "updateQuiet", true, null);
        choice("How often to check", "updateHours", 12, new int[]{6, 12, 24, 168},
                "Every 6 hours", "Twice a day", "Once a day", "Once a week");
        if (!getPackageManager().canRequestPackageInstalls())
            row("Allow this app to update itself", "Needed once, so updates can install quietly",
                    () -> open(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + getPackageName()))));
        String note = p.getString("updateNote", null);
        row("Check for an update now", note != null ? note : "Version " + Updater.installed(this), this::updateNow);
        row("See this app on GitHub", "Source code and past versions",
                () -> open(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Eli1230t2/simple-home"))));

        header("Start over");
        row("Reset sizes and colors", "Keeps your apps, people, widgets and town", () -> confirm(
                "Reset sizes and colors?", "Reset", () -> {
                    SharedPreferences.Editor e = p.edit();
                    for (String key : p.getAll().keySet())
                        if (!KEEP.contains(key)) e.remove(key);
                    e.apply();
                }));
        row("Go back to the usual apps", "Replaces the apps on the page with the starting set", () -> confirm(
                "Go back to the usual apps?", "Replace", () -> p.edit().remove("apps").apply()));
    }

    private static final List<String> KEEP = List.of("apps", "people", "widgets", "town", "lat", "lon",
            "weather", "weatherAt", "autoUpdate", "updateQuiet", "updateHours", "updateNote", "askCall");

    private void confirm(String question, String yes, Runnable action) {
        new AlertDialog.Builder(this).setTitle(question)
                .setPositiveButton(yes, (d, w) -> { action.run(); build(); })
                .setNegativeButton("Cancel", null).show();
    }

    private void orderPage() {
        List<String> parts = Store.sections(this);
        arrange("Order of the page", parts, s -> {
            switch (s) {
                case "clock": return "Time and weather";
                case "widgets": return "Widgets";
                case "people": return "People to call";
                default: return "Apps";
            }
        }, false, () -> Store.prefs(this).edit().putString("sections", String.join(",", parts)).apply(), null);
    }

    // ---- apps ----

    private List<LauncherActivityInfo> installedApps() {
        List<LauncherActivityInfo> all = new ArrayList<>(getSystemService(LauncherApps.class)
                .getActivityList(null, Process.myUserHandle()));
        all.sort((a, b) -> a.getLabel().toString().compareToIgnoreCase(b.getLabel().toString()));
        return all;
    }

    private void chooseApps() {
        List<LauncherActivityInfo> all = installedApps();
        List<String> chosen = Store.apps(this);
        String[] labels = new String[all.size()];
        boolean[] on = new boolean[all.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = all.get(i).getLabel().toString();
            on[i] = chosen.contains(all.get(i).getComponentName().flattenToString());
        }
        new AlertDialog.Builder(this).setTitle("Add or remove apps")
                .setMultiChoiceItems(labels, on, (d, i, checked) -> {
                    String name = all.get(i).getComponentName().flattenToString();
                    chosen.remove(name);
                    if (checked) chosen.add(name);
                })
                .setPositiveButton("Save", (d, w) -> { Store.saveApps(this, chosen); build(); })
                .setNegativeButton("Cancel", null).show();
    }

    private void orderApps() {
        List<String> apps = Store.apps(this);
        PackageManager pm = getPackageManager();
        arrange("Order of apps", apps, flat -> {
            try {
                return pm.getActivityInfo(Store.component(flat), 0).loadLabel(pm).toString();
            } catch (PackageManager.NameNotFoundException e) { return "(removed app)"; }
        }, true, () -> Store.saveApps(this, apps), null);
    }

    // ---- weather, updates ----

    private void chooseTown() {
        EditText box = new EditText(this);
        box.setSingleLine(true);
        box.setHint("Town or ZIP code");
        FrameLayout pad = new FrameLayout(this);
        pad.setPadding(dp(24), dp(8), dp(24), 0);
        pad.addView(box);
        new AlertDialog.Builder(this).setTitle("Town for the weather").setView(pad)
                .setPositiveButton("Save", (d, w) -> {
                    String town = box.getText().toString().trim();
                    if (town.isEmpty()) return;
                    work(() -> {
                        String found = Weather.setTown(this, town);
                        return found == null ? "No town called " + town + " was found" : "Weather set to " + found;
                    }, "Could not look that up. Check the internet connection.");
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void updateNow() {
        toast("Checking...");
        work(() -> {
            Updater.Release r = Updater.check(this);
            if (r == null) {
                Store.prefs(this).edit().remove("updateNote").apply();
                return "You have the newest version";
            }
            Updater.install(this, r, true);
            return "Installing version " + r.version;
        }, "Could not check for an update. Try again later.");
    }

    private interface Job { String run() throws Exception; }

    private void work(Job job, String problem) {
        new Thread(() -> {
            String message;
            try { message = job.run(); } catch (Exception e) { message = problem; }
            String m = message;
            runOnUiThread(() -> { toast(m); if (!isFinishing()) build(); });
        }).start();
    }

    // ---- widgets ----

    private String widgetName(JSONObject w) {
        AppWidgetProviderInfo i = AppWidgetManager.getInstance(this).getAppWidgetInfo(w.optInt("id"));
        return i == null ? "(removed widget)" : widgetName(i);
    }

    private String widgetName(AppWidgetProviderInfo i) {
        PackageManager pm = getPackageManager();
        String app;
        try {
            app = pm.getApplicationInfo(i.provider.getPackageName(), 0).loadLabel(pm).toString();
        } catch (PackageManager.NameNotFoundException e) { app = i.provider.getPackageName(); }
        return app + ": " + i.loadLabel(pm);
    }

    private void chooseWidget() {
        List<AppWidgetProviderInfo> all = new ArrayList<>(
                AppWidgetManager.getInstance(this).getInstalledProviders());
        all.sort((a, b) -> widgetName(a).compareToIgnoreCase(widgetName(b)));
        String[] labels = new String[all.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = widgetName(all.get(i));
        new AlertDialog.Builder(this).setTitle("Add a widget").setItems(labels, (d, i) -> {
            ComponentName provider = all.get(i).provider;
            widgetId = host.allocateAppWidgetId();
            if (AppWidgetManager.getInstance(this).bindAppWidgetIdIfAllowed(widgetId, provider)) setUpWidget();
            else startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider), BIND_WIDGET);
        }).setNegativeButton("Cancel", null).show();
    }

    private void setUpWidget() {
        AppWidgetProviderInfo info = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId);
        if (info == null) { dropWidget(); return; }
        if (info.configure == null) { keepWidget(); return; }
        try {
            host.startAppWidgetConfigureActivityForResult(this, widgetId, 0, SET_UP_WIDGET, null);
        } catch (ActivityNotFoundException | SecurityException e) { keepWidget(); }
    }

    private void keepWidget() {
        AppWidgetProviderInfo info = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId);
        if (info == null) { dropWidget(); return; }
        float density = getResources().getDisplayMetrics().density;
        int cell = getResources().getDisplayMetrics().widthPixels / 4;
        int cols = Math.min(4, Math.max(1, (int) Math.ceil(info.minWidth / (double) cell)));
        int rows = Math.min(4, Math.max(1, (int) Math.ceil(info.minHeight / density / 96)));
        List<JSONObject> widgets = Store.list(this, "widgets");
        widgets.add(Store.object("id", widgetId, "c", cols, "r", rows));
        Store.saveList(this, "widgets", widgets);
        widgetId = -1;
        build();
    }

    private void dropWidget() {
        if (widgetId != -1) host.deleteAppWidgetId(widgetId);
        widgetId = -1;
    }

    private void resizeWidget(JSONObject w) {
        String[] labels = new String[16];
        for (int i = 0; i < 16; i++) labels[i] = (i % 4 + 1) + " wide, " + (i / 4 + 1) + " tall";
        new AlertDialog.Builder(this).setTitle("Widget size")
                .setSingleChoiceItems(labels, (w.optInt("r", 1) - 1) * 4 + w.optInt("c", 4) - 1, (d, i) -> {
                    List<JSONObject> all = Store.list(this, "widgets");
                    for (JSONObject o : all) if (o.optInt("id") == w.optInt("id")) {
                        all.set(all.indexOf(o), Store.object("id", w.optInt("id"), "c", i % 4 + 1, "r", i / 4 + 1));
                        break;
                    }
                    Store.saveList(this, "widgets", all);
                    d.dismiss();
                    build();
                }).setNegativeButton("Cancel", null).show();
    }

    // ---- results from other screens ----

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        boolean ok = result == RESULT_OK;
        if (request == BIND_WIDGET) { if (ok) setUpWidget(); else dropWidget(); }
        if (request == SET_UP_WIDGET) { if (ok) keepWidget(); else dropWidget(); }
        if (request == PICK_PERSON && ok && data != null && data.getData() != null) addPerson(data.getData());
    }

    private void addPerson(Uri picked) {
        String[] want = {ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER};
        try (Cursor c = getContentResolver().query(picked, want, null, null, null)) {
            if (c == null || !c.moveToFirst() || c.getString(1) == null) {
                toast("That contact has no phone number");
                return;
            }
            String name = c.getString(0) == null ? c.getString(1) : c.getString(0);
            List<JSONObject> people = Store.list(this, "people");
            people.add(Store.object("name", name, "number", c.getString(1)));
            Store.saveList(this, "people", people);
        } catch (RuntimeException e) {
            toast("That contact could not be added");
        }
    }

    // ---- building blocks ----

    private interface Action<T> { void on(T item); }
    private interface Name<T> { String of(T item); }

    private static <T> String names(List<T> items, Name<T> name) {
        List<String> out = new ArrayList<>();
        for (T t : items) out.add(name.of(t));
        return String.join(", ", out);
    }

    /** A list with up, down and remove buttons. Changes are saved as they are made. */
    private <T> void arrange(String title, List<T> items, Name<T> name, boolean removable,
                             Runnable save, Action<T> resize) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(8), 0);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(scroll)
                .setPositiveButton("Done", null).setOnDismissListener(d -> build()).create();
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            box.removeAllViews();
            for (int i = 0; i < items.size(); i++) {
                int at = i;
                T item = items.get(i);
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                TextView label = new TextView(this);
                label.setText(name.of(item));
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
                row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
                if (resize != null) small(row, "Size", "Change size of " + name.of(item), true,
                        () -> { dialog.dismiss(); resize.on(item); });
                small(row, "\u25B2", "Move " + name.of(item) + " up", at > 0,
                        () -> { Collections.swap(items, at, at - 1); save.run(); draw[0].run(); });
                small(row, "\u25BC", "Move " + name.of(item) + " down", at < items.size() - 1,
                        () -> { Collections.swap(items, at, at + 1); save.run(); draw[0].run(); });
                if (removable) small(row, "\u2715", "Remove " + name.of(item), true, () -> {
                    T gone = items.remove(at);
                    if (gone instanceof JSONObject && ((JSONObject) gone).has("id"))
                        host.deleteAppWidgetId(((JSONObject) gone).optInt("id"));
                    save.run();
                    draw[0].run();
                });
                box.addView(row);
            }
        };
        draw[0].run();
        dialog.show();
    }

    private void small(LinearLayout row, String text, String description, boolean enabled, Runnable action) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setContentDescription(description);
        b.setEnabled(enabled);
        b.setAlpha(enabled ? 1 : 0.3f);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setOnClickListener(v -> action.run());
        row.addView(b, new LinearLayout.LayoutParams(text.length() > 1 ? -2 : dp(44), dp(52)));
    }

    private void header(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setTextColor(color(android.R.attr.colorAccent));
        t.setPadding(0, dp(24), 0, dp(4));
        page.addView(t);
    }

    private void choice(String title, String key, int normally, int[] values, String... labels) {
        int now = Store.prefs(this).getInt(key, normally), at = -1;
        for (int i = 0; i < values.length; i++) if (values[i] == now) at = i;
        int selected = at;
        row(title, at < 0 ? String.valueOf(now) : labels[at], () -> new AlertDialog.Builder(this).setTitle(title)
                .setSingleChoiceItems(labels, selected, (d, i) -> {
                    SharedPreferences.Editor e = Store.prefs(this).edit().putInt(key, values[i]);
                    if (key.equals("unit")) e.remove("weather").remove("weatherAt");
                    e.apply();
                    if (key.equals("updateHours")) UpdateJob.schedule(this);
                    d.dismiss();
                    build();
                }).setNegativeButton("Cancel", null).show());
    }

    private void toggle(String title, String key, boolean normally, Runnable after) {
        boolean on = Store.prefs(this).getBoolean(key, normally);
        row(title, on ? "On" : "Off", () -> {
            Store.prefs(this).edit().putBoolean(key, !on).apply();
            if (after != null) after.run();
            build();
        });
    }

    private void row(String title, String detail, Runnable action) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(12), 0, dp(12));
        TypedValue ripple = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        box.setBackgroundResource(ripple.resourceId);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        t.setTextColor(color(android.R.attr.textColorPrimary));
        TextView d = new TextView(this);
        d.setText(detail);
        d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        box.addView(t);
        box.addView(d);
        box.setOnClickListener(v -> action.run());
        page.addView(box, new LinearLayout.LayoutParams(-1, -2));
    }

    private int color(int attr) {
        android.content.res.TypedArray a = obtainStyledAttributes(new int[]{attr});
        int c = a.getColor(0, 0xFF888888);
        a.recycle();
        return c;
    }

    private void open(Intent i) {
        try { startActivity(i); } catch (ActivityNotFoundException e) { toast("This phone does not have that screen"); }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
