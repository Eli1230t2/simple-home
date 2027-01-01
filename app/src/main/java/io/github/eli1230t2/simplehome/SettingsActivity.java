package io.github.eli1230t2.simplehome;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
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
    private static final int BE_HOME = 4, SAVE_FILE = 5, OPEN_FILE = 6;

    private LinearLayout page;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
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
        row("Choose apps", "Add, remove or move them", () -> PickActivity.open(this, PickActivity.APPS));
        int folders = Folders.all(this).size();
        row("Folders", folders == 0 ? "None yet. Put games or shopping apps together" : folders == 1 ? "1 folder" : folders + " folders",
                () -> PickActivity.open(this, PickActivity.FOLDERS));
        choice("Apps in each folder row", "folderCols", 3, new int[]{2, 3, 4}, "2", "3", "4");
        choice("Icon size in folders", "folderIcon", 74, new int[]{60, 74, 90}, "Medium", "Large", "Extra large");
        toggle("Put new apps on the home screen", "addNew", false, null);
        toggle("Lock the home screen, so holding an app does nothing", "lock", false, null);
        toggle("Show the All apps link", "allApps", true, null);
        toggle("List apps in All apps even if they are in a folder", "listGrouped", true, null);
        int hidden = Store.hidden(this).size();
        row("Hide apps", hidden == 0 ? "Keep apps out of the All apps list" : hidden + " hidden from All apps",
                () -> PickActivity.open(this, PickActivity.HIDDEN));
        toggle("Find hidden apps when searching All apps", "findHidden", false, null);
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
        List<JSONObject> people = Store.list(this, "people");
        row("Choose people", people.isEmpty() ? "Nobody added yet" : names(people, o -> o.optString("name")),
                () -> PickActivity.open(this, PickActivity.PEOPLE));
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
        int count = Store.list(this, "widgets").size();
        row("Choose widgets", count == 0 ? "None yet. For example a remote or a light button" : count + " on your home screen",
                () -> PickActivity.open(this, PickActivity.WIDGETS));
        choice("Height of each widget row", "widgetRow", 96, new int[]{80, 96, 120}, "Short", "Medium", "Tall");

        header("The page");
        row("Order of the page", "Move the time, widgets, people and apps", this::orderPage);
        row("Change the wallpaper", "Pick a picture", () -> open(new Intent(Intent.ACTION_SET_WALLPAPER)));
        choice("Darken the wallpaper", "dim", 0, new int[]{0, 20, 40, 60}, "No", "A little", "More", "A lot");
        toggle("Dark text, for light wallpapers", "darkText", false, null);
        toggle("Shadow behind text", "shadow", true, null);
        toggle("Turn sideways with the phone", "rotate", false, null);
        toggle("Swipe down at the top for notifications", "swipeDown", true, null);
        toggle("Home button goes to the top of the page", "homeTop", true, null);
        toggle("Small buzz when tapping", "buzz", true, null);
        toggle("Keep the links at the bottom faint", "faintLink", true, null);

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

        header("Save and restore");
        row("Save this setup to a file", "Apps, folders, people and settings. It holds names and phone numbers, so keep it private",
                () -> pickFile(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                        .putExtra(Intent.EXTRA_TITLE, "simple-home-backup.json"), SAVE_FILE));
        row("Restore a setup from a file", "Replaces what is here now. Widgets have to be added again on a new phone",
                () -> pickFile(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), OPEN_FILE));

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

    private static final List<String> KEEP = List.of("apps", "folders", "addNew", "listGrouped", "lock", "hidden", "findHidden", "people", "widgets", "town", "lat", "lon",
            "weather", "weatherAt", "autoUpdate", "updateQuiet", "updateHours", "updateNote", "askCall");

    private void confirm(String question, String yes, Runnable action) {
        new AlertDialog.Builder(this).setTitle(question)
                .setPositiveButton(yes, (d, w) -> { action.run(); build(); })
                .setNegativeButton("Cancel", null).show();
    }

    private void pickFile(Intent i, int request) {
        try {
            startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE), request);
        } catch (ActivityNotFoundException e) { toast("This phone has no files app"); }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        Uri file = result == RESULT_OK && data != null ? data.getData() : null;
        if (file == null) return;
        if (request == SAVE_FILE) work(() -> {
            Backup.save(this, file);
            return "Saved";
        }, "That could not be saved");
        if (request == OPEN_FILE) confirm("Replace this setup with the one in the file?", "Restore", () -> work(() -> {
            Backup.restore(this, file);
            UpdateJob.schedule(this);
            return "Restored";
        }, "That file is not a Simple Home setup"));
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
        }, () -> Store.prefs(this).edit().putString("sections", String.join(",", parts)).apply());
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

    // ---- building blocks ----

    private interface Name<T> { String of(T item); }

    private static <T> String names(List<T> items, Name<T> name) {
        List<String> out = new ArrayList<>();
        for (T t : items) out.add(name.of(t));
        return String.join(", ", out);
    }

    /** A list with up and down buttons. Changes are saved as they are made. */
    private <T> void arrange(String title, List<T> items, Name<T> name, Runnable save) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(8), 0);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            box.removeAllViews();
            for (int i = 0; i < items.size(); i++) {
                int at = i;
                String text = name.of(items.get(i));
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                TextView label = new TextView(this);
                label.setText(text);
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
                row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
                small(row, "\u25B2", "Move " + text + " up", at > 0,
                        () -> { Collections.swap(items, at, at - 1); save.run(); draw[0].run(); });
                small(row, "\u25BC", "Move " + text + " down", at < items.size() - 1,
                        () -> { Collections.swap(items, at, at + 1); save.run(); draw[0].run(); });
                box.addView(row);
            }
        };
        draw[0].run();
        new AlertDialog.Builder(this).setTitle(title).setView(scroll)
                .setPositiveButton("Done", null).setOnDismissListener(d -> build()).show();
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
