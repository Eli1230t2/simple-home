package io.github.eli1230t2.simplehome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The menus for holding an app or a folder, used by the home screen and the All apps list. */
final class Menus {
    private Menus() {}

    static final class Menu {
        private final Activity a;
        private final String title;
        private final List<String> labels = new ArrayList<>();
        private final List<Runnable> actions = new ArrayList<>();
        Menu(Activity a, String title) { this.a = a; this.title = title; }
        Menu add(String label, Runnable action) { labels.add(label); actions.add(action); return this; }
        void show() {
            dialog(a).setTitle(title)
                    .setItems(labels.toArray(new String[0]), (d, i) -> actions.get(i).run())
                    .setNegativeButton("Cancel", null).show();
        }
    }

    static AlertDialog.Builder dialog(Activity a) {
        return a instanceof HomeActivity
                ? new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                : new AlertDialog.Builder(a);
    }

    /** Asks which folder, or for the name of a new one, and puts the apps there. */
    static void addToFolder(Activity a, List<String> entries, boolean fromHome, Runnable done) {
        List<String> apps = new ArrayList<>(entries);
        apps.removeIf(Folders::is);
        if (apps.isEmpty()) { toast(a, "Pick at least one app. Folders can't go inside folders"); return; }
        Menu m = new Menu(a, "Add to folder");
        m.add("New folder", () -> askName(a, "Name of the folder", "", name -> {
            Folders.create(a, name, apps, fromHome);
            done.run();
        }));
        for (Folders.Folder f : Folders.all(a)) m.add(f.name, () -> {
            Folders.add(a, f, apps);
            toast(a, "Added to " + f.name);
            done.run();
        });
        m.show();
    }

    static Menu folder(Activity a, Folders.Folder f, Runnable done) {
        boolean home = Folders.onHome(a, f);
        return new Menu(a, f.name)
                .add("Choose what is in it", () -> PickActivity.openFolder(a, f.id))
                .add("Rename", () -> askName(a, "Name of the folder", f.name, name -> {
                    f.name = name;
                    Folders.save(a, f);
                    done.run();
                }))
                .add("Color", () -> {
                    int now = -1;
                    for (int i = 0; i < Folders.COLORS.length; i++) if (Folders.COLORS[i] == f.color) now = i;
                    dialog(a).setTitle("Color").setSingleChoiceItems(Folders.COLOR_NAMES, now, (d, i) -> {
                        f.color = Folders.COLORS[i];
                        Folders.save(a, f);
                        d.dismiss();
                        done.run();
                    }).setNegativeButton("Cancel", null).show();
                })
                .add(home ? "Remove from home screen" : "Add to home screen", () -> {
                    Folders.setOnHome(a, f, !home);
                    if (home) toast(a, f.name + " is still in Home screen settings, Folders");
                    done.run();
                })
                .add(f.inAll ? "Take out of All apps" : "Show in All apps", () -> {
                    f.inAll = !f.inAll;
                    Folders.save(a, f);
                    done.run();
                })
                .add("Delete folder", () -> dialog(a).setTitle("Delete " + f.name + "?")
                        .setMessage("The apps in it stay on the phone.")
                        .setPositiveButton("Delete", (d, w) -> { Folders.delete(a, f); done.run(); })
                        .setNegativeButton("Cancel", null).show());
    }

    static void askName(Activity a, String title, String now, Consumer<String> then) {
        AlertDialog.Builder b = dialog(a);
        EditText box = new EditText(b.getContext());
        box.setSingleLine(true);
        box.setHint("Name");
        box.setText(now);
        box.setSelection(now.length());
        FrameLayout pad = new FrameLayout(b.getContext());
        pad.setPadding(dp(a, 24), dp(a, 8), dp(a, 24), 0);
        pad.addView(box);
        b.setTitle(title).setView(pad).setPositiveButton("Save", (d, w) -> {
            String name = box.getText().toString().trim();
            then.accept(name.isEmpty() ? "Folder" : name);
        }).setNegativeButton("Cancel", null).show();
    }

    static void appInfo(Activity a, String pkg) {
        try {
            a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", pkg, null)));
        } catch (ActivityNotFoundException e) { toast(a, "This phone does not have that screen"); }
    }

    /** The bar at the bottom while choosing several apps. A null label leaves that button out. */
    static LinearLayout bar(Activity a, int count, Runnable done, String one, Runnable first,
                            String two, Runnable second, String three, Runnable third) {
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setPadding(dp(a, 16), dp(a, 10), dp(a, 16), dp(a, 10));
        bar.setClickable(true);
        GradientDrawable back = new GradientDrawable();
        back.setColor(0xFA26272B);
        back.setCornerRadius(dp(a, 26));
        bar.setBackground(back);
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(a);
        title.setText(count == 1 ? "1 selected" : count + " selected");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setPadding(dp(a, 6), 0, 0, 0);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(button(a, "Cancel", true, done), new LinearLayout.LayoutParams(-2, dp(a, 48)));
        bar.addView(top);
        LinearLayout row = new LinearLayout(a);
        row.setBaselineAligned(false);
        String[] labels = {one, two, three};
        Runnable[] actions = {first, second, third};
        for (int i = 0; i < 3; i++) if (labels[i] != null)
            row.addView(button(a, labels[i], count > 0, actions[i]), new LinearLayout.LayoutParams(0, dp(a, 52), 1));
        bar.addView(row);
        return bar;
    }

    private static Button button(Activity a, String text, boolean enabled, Runnable action) {
        Button b = new Button(a, null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(0xFF9DB8FF);
        b.setMaxLines(1);
        b.setAutoSizeTextTypeUniformWithConfiguration(10, 17, 1, TypedValue.COMPLEX_UNIT_SP);
        b.setMinWidth(0);
        b.setMinimumWidth(dp(a, 72));
        b.setPadding(dp(a, 4), 0, dp(a, 4), 0);
        b.setEnabled(enabled);
        b.setAlpha(enabled ? 1 : 0.35f);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    static void toast(Activity a, String s) { Toast.makeText(a, s, Toast.LENGTH_LONG).show(); }

    private static int dp(Activity a, float v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }
}
