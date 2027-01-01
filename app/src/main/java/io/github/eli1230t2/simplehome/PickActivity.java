package io.github.eli1230t2.simplehome;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Parcel;
import android.os.Process;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/** Full pages, with pictures, for choosing apps, people and widgets. Changes save right away. */
public class PickActivity extends Activity {
    static final String APPS = "apps", ALL = "all", HIDDEN = "hidden", FOLDERS = "folders", FOLDER = "folder", PEOPLE = "people", WIDGETS = "widgets";
    private static final int BIND_WIDGET = 2, SET_UP_WIDGET = 3;

    private static final class Row {
        String title, detail, key;
        boolean header, inner;
        Boolean checked;
        Supplier<Drawable> picture;
        AppWidgetProviderInfo preview;
        Runnable tap, hold;
        final List<Object[]> buttons = new ArrayList<>(); // text, description, enabled, action

        Row(String title, String detail) { this.title = title; this.detail = detail; }
        Row button(String text, String description, boolean enabled, Runnable action) {
            buttons.add(new Object[]{text, description, enabled, action});
            return this;
        }
    }

    private static final class Contact {
        String name, number, type, photo;
    }

    private final List<Row> rows = new ArrayList<>();
    private final ExecutorService worker = Executors.newFixedThreadPool(3);
    private final LruCache<String, Drawable> pictures = new LruCache<>(250);
    private final Set<String> open = new HashSet<>();
    private String what, query = "";
    private ListView list;
    private AppWidgetHost host;
    private int widgetId = -1;
    private int textColor, quietColor, accent;

    private List<LauncherActivityInfo> apps = new ArrayList<>();
    private List<ShortcutInfo> shortcuts = new ArrayList<>();
    private List<Contact> contacts = new ArrayList<>();
    private final Map<String, List<AppWidgetProviderInfo>> widgets = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private boolean loaded;
    private FrameLayout barSlot;
    private Set<String> selected; // null unless several apps are being chosen

    static void open(Context c, String what) {
        c.startActivity(new Intent(c, PickActivity.class).putExtra("what", what));
    }

    static void openFolder(Context c, String id) {
        c.startActivity(new Intent(c, PickActivity.class).putExtra("what", FOLDER).putExtra("folder", id));
    }

    private Folders.Folder folder() {
        String id = getIntent().getStringExtra("folder");
        return id == null ? null : Folders.get(this, id);
    }

    private String folderName() {
        Folders.Folder f = folder();
        return f == null ? "Folder" : f.name;
    }

    @Override protected void onResume() {
        super.onResume();
        if (loaded) show();
    }

    @Override public void onBackPressed() {
        if (selected == null) { super.onBackPressed(); return; }
        stopSelecting();
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        what = getIntent().getStringExtra("what");
        if (what == null) { finish(); return; }
        if (state != null) widgetId = state.getInt("widgetId", -1);
        host = new AppWidgetHost(getApplicationContext(), HomeActivity.HOST_ID);
        textColor = color(android.R.attr.textColorPrimary);
        quietColor = color(android.R.attr.textColorSecondary);
        accent = color(android.R.attr.colorAccent);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        TextView title = text(what.equals(APPS) ? "Apps" : what.equals(ALL) ? "All apps" : what.equals(HIDDEN) ? "Hide apps"
                : what.equals(FOLDERS) ? "Folders" : what.equals(FOLDER) ? folderName() : what.equals(PEOPLE) ? "People to call" : "Widgets",
                28, textColor);
        title.setPadding(dp(20), dp(20), dp(20), dp(10));
        page.addView(title);

        EditText search = new EditText(this);
        search.setHint("Search");
        search.setSingleLine(true);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        search.setPadding(dp(20), dp(12), dp(20), dp(12));
        GradientDrawable box = new GradientDrawable();
        box.setColor((textColor & 0x00FFFFFF) | 0x1F000000);
        box.setCornerRadius(dp(26));
        search.setBackground(box);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                query = s.toString().trim().toLowerCase();
                show();
                list.setSelection(0);
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.setMargins(dp(16), 0, dp(16), dp(8));
        page.addView(search, sp);

        list = new ListView(this);
        list.setDivider(null);
        list.setClipToPadding(false);
        list.setAdapter(adapter);
        page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        barSlot = new FrameLayout(this);
        barSlot.setPadding(dp(10), 0, dp(10), 0);
        page.addView(barSlot, new LinearLayout.LayoutParams(-1, -2));
        // Keeps the keyboard down until the search box is tapped.
        page.setFocusableInTouchMode(true);
        page.requestFocus();
        page.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets b = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(b.left, b.top, b.right, b.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(page);
        load();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("widgetId", widgetId);
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    // ---- reading what there is to choose from ----

    private void load() {
        show();
        worker.execute(() -> {
            List<LauncherActivityInfo> a = new ArrayList<>();
            List<Contact> p = new ArrayList<>();
            Map<String, List<AppWidgetProviderInfo>> w = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            List<ShortcutInfo> offered = new ArrayList<>();
            if (what.equals(APPS) || what.equals(FOLDER)) {
                offered.addAll(Shortcuts.all(this));
                offered.sort((x, y) -> Shortcuts.label(x).compareToIgnoreCase(Shortcuts.label(y)));
            }
            if (!what.equals(PEOPLE) && !what.equals(WIDGETS)) {
                a.addAll(getSystemService(LauncherApps.class).getActivityList(null, Process.myUserHandle()));
                a.sort((x, y) -> x.getLabel().toString().compareToIgnoreCase(y.getLabel().toString()));
            } else if (what.equals(PEOPLE)) {
                if (canReadContacts()) p = readContacts();
            } else {
                for (AppWidgetProviderInfo i : AppWidgetManager.getInstance(this).getInstalledProviders())
                    w.computeIfAbsent(appName(i.provider.getPackageName()), k -> new ArrayList<>()).add(i);
            }
            List<Contact> people = p;
            runOnUiThread(() -> {
                apps = a;
                shortcuts = offered;
                contacts = people;
                widgets.clear();
                widgets.putAll(w);
                loaded = true;
                show();
            });
        });
    }

    private boolean canReadContacts() {
        return checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
    }

    private List<Contact> readContacts() {
        List<Contact> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String[] want = {Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.PHOTO_URI};
        try (Cursor c = getContentResolver().query(Phone.CONTENT_URI, want, null, null,
                Phone.SORT_KEY_PRIMARY + " COLLATE LOCALIZED")) {
            while (c != null && c.moveToNext()) {
                Contact p = new Contact();
                p.number = c.getString(1);
                if (p.number == null || p.number.isEmpty()) continue;
                p.name = c.getString(0) == null ? p.number : c.getString(0);
                p.type = Phone.getTypeLabel(getResources(), c.getInt(2), c.getString(3)).toString();
                p.photo = c.getString(4);
                if (seen.add(p.name + "|" + digits(p.number))) out.add(p);
            }
        } catch (RuntimeException ignored) { }
        return out;
    }

    private static String digits(String number) {
        String d = number.replaceAll("\\D", "");
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    private String appName(String pkg) {
        PackageManager pm = getPackageManager();
        try {
            return pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString();
        } catch (PackageManager.NameNotFoundException e) { return pkg; }
    }

    private Drawable appIcon(String pkg) {
        try {
            return getPackageManager().getApplicationIcon(pkg);
        } catch (PackageManager.NameNotFoundException e) { return null; }
    }

    private boolean matches(String... texts) {
        if (query.isEmpty()) return true;
        for (String t : texts) if (t != null && t.toLowerCase().contains(query)) return true;
        return false;
    }

    // ---- the three pages ----

    private void show() {
        rows.clear();
        showBar();
        if (what.equals(APPS) || what.equals(FOLDER)) showApps();
        else if (what.equals(FOLDERS)) showFolders();
        else if (what.equals(ALL)) showAll();
        else if (what.equals(HIDDEN)) showHidden();
        else if (what.equals(PEOPLE)) showPeople();
        else showWidgets();
        if (!loaded) rows.add(new Row("Loading...", null));
        else if (!query.isEmpty() && rows.stream().allMatch(r -> r.header))
            rows.add(new Row("Nothing matches \"" + query + "\"", null));
        adapter.notifyDataSetChanged();
    }

    /** Every app on the phone, top to bottom, with folders first. Tapping one opens it. */
    private void showAll() {
        Set<String> hidden = Store.hidden(this), grouped = new HashSet<>();
        boolean findHidden = !query.isEmpty() && Store.prefs(this).getBoolean("findHidden", false);
        if (query.isEmpty()) for (Folders.Folder f : Folders.all(this)) {
            if (!f.inAll) continue;
            if (!Store.prefs(this).getBoolean("listGrouped", true)) grouped.addAll(f.apps);
            boolean isOpen = open.contains(f.id);
            Row r = folderRow(f, count(f) + (isOpen ? "  \u25B2" : "  \u25BC"));
            r.tap = () -> { if (!open.remove(f.id)) open.add(f.id); show(); };
            r.hold = () -> Menus.folder(this, f, this::show).show();
            rows.add(r);
            if (isOpen) for (String entry : f.apps)
                if (Entries.exists(this, entry)) rows.add(appRow(Entries.name(this, entry), entry, f));
        }
        for (LauncherActivityInfo a : apps) {
            String name = a.getLabel().toString(), flat = a.getComponentName().flattenToString();
            if (!matches(name) || grouped.contains(flat)) continue;
            if (!findHidden && hidden.contains(a.getComponentName().getPackageName())) continue;
            rows.add(appRow(name, flat, null));
        }
    }

    private static String count(Folders.Folder f) { return f.apps.size() == 1 ? "1 app" : f.apps.size() + " apps"; }

    private Row folderRow(Folders.Folder f, String detail) {
        Row r = new Row(f.name, detail);
        r.key = "folder:" + f.id + f.color + f.apps;
        r.picture = () -> Entries.folderIcon(this, f);
        return r;
    }

    private Row appRow(String name, String entry, Folders.Folder inside) {
        Row r = new Row(name, null);
        r.key = entry;
        r.inner = inside != null;
        r.picture = () -> entryIcon(entry);
        if (selected != null) {
            r.checked = selected.contains(entry);
            r.tap = () -> { if (!selected.remove(entry)) selected.add(entry); show(); };
            return r;
        }
        r.tap = () -> {
            try {
                Entries.open(this, entry);
            } catch (RuntimeException e) { Menus.toast(this, "That could not be opened"); }
        };
        r.hold = () -> appOptions(name, entry, inside);
        return r;
    }

    /** What holding an app in the All apps list offers. */
    private void appOptions(String name, String entry, Folders.Folder inside) {
        String pkg = Entries.pkg(entry);
        boolean onHome = Store.apps(this).contains(entry), isHidden = Store.hidden(this).contains(pkg);
        Menus.Menu m = new Menus.Menu(this, name);
        if (inside != null) m.add("Remove from " + inside.name, () -> {
            Folders.takeOut(this, inside, entry, false);
            show();
        });
        else m.add("Add to folder", () -> Menus.addToFolder(this, List.of(entry), false, this::show));
        m.add("Select apps", () -> {
            selected = new java.util.LinkedHashSet<>(List.of(entry));
            show();
        });
        m.add(onHome ? "Remove from home screen" : "Add to home screen", () -> {
            List<String> now = Store.apps(this);
            if (!now.remove(entry)) now.add(entry);
            Store.saveApps(this, now);
            Menus.toast(this, name + (onHome ? " is off" : " is on") + " the home screen");
        });
        if (!Shortcuts.is(entry)) m.add(isHidden ? "Show in All apps" : "Hide from All apps", () -> {
            Store.setHidden(this, pkg, !isHidden);
            if (!isHidden) Menus.toast(this, name + " is hidden. Bring it back in Home screen settings, Hide apps");
            show();
        });
        m.add("App info", () -> Menus.appInfo(this, pkg));
        m.show();
    }

    private void stopSelecting() { selected = null; show(); }

    private void showBar() {
        barSlot.removeAllViews();
        if (selected == null) return;
        List<String> picked = new ArrayList<>(selected);
        barSlot.addView(Menus.bar(this, picked.size(), this::stopSelecting,
                "Home", () -> {
                    List<String> now = Store.apps(this);
                    for (String e : picked) if (!now.contains(e)) now.add(e);
                    Store.saveApps(this, now);
                    Menus.toast(this, "Added to the home screen");
                    stopSelecting();
                },
                "Folder", () -> Menus.addToFolder(this, picked, false, this::stopSelecting),
                "Hide", () -> {
                    for (String e : picked) if (!Shortcuts.is(e)) Store.setHidden(this, Entries.pkg(e), true);
                    Menus.toast(this, "Hidden. Bring them back in Home screen settings, Hide apps");
                    stopSelecting();
                }));
    }

    private void showFolders() {
        if (query.isEmpty()) {
            Row add = new Row("New folder", "Give it a name, then choose what goes in it");
            add.tap = () -> Menus.askName(this, "Name of the folder", "", name ->
                    openFolder(this, Folders.create(this, name, new ArrayList<>(), false).id));
            rows.add(add);
        }
        for (Folders.Folder f : Folders.all(this)) {
            if (!matches(f.name)) continue;
            boolean home = Folders.onHome(this, f);
            Row r = folderRow(f, count(f) + (home && f.inAll ? ", on the home screen and in All apps"
                    : home ? ", on the home screen" : f.inAll ? ", in All apps" : ", not showing anywhere"));
            r.tap = () -> Menus.folder(this, f, this::show).show();
            rows.add(r);
        }
    }

    private void showHidden() {
        Set<String> hidden = Store.hidden(this);
        if (query.isEmpty()) header("Apps with a check mark stay out of the All apps list");
        for (LauncherActivityInfo a : apps) {
            String name = a.getLabel().toString(), flat = a.getComponentName().flattenToString();
            String pkg = a.getComponentName().getPackageName();
            if (!matches(name)) continue;
            Row r = new Row(name, hidden.contains(pkg) ? "Hidden" : null);
            r.key = flat;
            r.picture = () -> entryIcon(flat);
            r.checked = hidden.contains(pkg);
            r.tap = () -> {
                Store.setHidden(this, pkg, !hidden.contains(pkg));
                keepPlace(0);
            };
            rows.add(r);
        }
    }

    /** Choosing what is on the home screen, or what is in one folder. */
    private void showApps() {
        boolean home = what.equals(APPS);
        List<String> chosen = chosen();
        if (query.isEmpty() && !chosen.isEmpty()) {
            header(home ? "On your home screen" : "In this folder");
            for (int i = 0; i < chosen.size(); i++) {
                String entry = chosen.get(i);
                Row r = new Row(Entries.name(this, entry), Folders.is(entry) ? "Folder"
                        : Shortcuts.is(entry) ? appName(Shortcuts.pkg(entry)) + " shortcut" : null);
                r.key = Folders.is(entry) ? entry + System.nanoTime() : entry;
                r.picture = () -> entryIcon(entry);
                arrange(r, chosen, i, () -> saveChosen(chosen), null);
            }
        }
        if (home && !Folders.all(this).isEmpty()) {
            header("Folders");
            for (Folders.Folder f : Folders.all(this))
                if (matches(f.name)) choice(f.name, count(f), Folders.entry(f), chosen);
        }
        header("All apps");
        for (LauncherActivityInfo a : apps) {
            String name = a.getLabel().toString();
            String flat = a.getComponentName().flattenToString();
            if (matches(name) && offered(flat, chosen)) choice(name, null, flat, chosen);
        }
        List<ShortcutInfo> found = new ArrayList<>();
        for (ShortcutInfo s : shortcuts)
            if (matches(Shortcuts.label(s), appName(s.getPackage())) && offered(Shortcuts.entry(s), chosen)) found.add(s);
        if (!found.isEmpty()) header("Shortcuts inside apps");
        for (ShortcutInfo s : found)
            choice(Shortcuts.label(s), appName(s.getPackage()), Shortcuts.entry(s), chosen);
    }

    /** Hidden apps stay out of the list, unless they are already chosen or a search may find them. */
    private boolean offered(String entry, List<String> chosen) {
        return chosen.contains(entry) || !Store.hidden(this).contains(Entries.pkg(entry))
                || !query.isEmpty() && Store.prefs(this).getBoolean("findHidden", false);
    }

    private List<String> chosen() {
        if (what.equals(APPS)) return Store.apps(this);
        Folders.Folder f = folder();
        return f == null ? new ArrayList<>() : f.apps;
    }

    private void saveChosen(List<String> now) {
        if (what.equals(APPS)) { Store.saveApps(this, now); return; }
        Folders.Folder f = folder();
        if (f == null) return;
        f.apps = new ArrayList<>(now);
        Folders.add(this, f, new ArrayList<>());
    }

    private void choice(String name, String detail, String entry, List<String> chosen) {
        Row r = new Row(name, detail);
        r.key = entry;
        r.picture = () -> entryIcon(entry);
        r.checked = chosen.contains(entry);
        r.tap = () -> {
            if (Folders.is(entry)) {
                Folders.Folder f = Folders.get(this, Folders.id(entry));
                if (f != null) Folders.setOnHome(this, f, !Folders.onHome(this, f));
            } else {
                List<String> now = chosen();
                if (!now.remove(entry)) now.add(entry);
                saveChosen(now);
            }
            keepPlace(0);
        };
        rows.add(r);
    }

    private Drawable entryIcon(String entry) { return Entries.icon(this, entry); }

    private void showPeople() {
        List<JSONObject> people = Store.list(this, "people");
        if (query.isEmpty() && !people.isEmpty()) {
            header("On your home screen");
            for (int i = 0; i < people.size(); i++) {
                JSONObject p = people.get(i);
                String name = p.optString("name"), photo = p.optString("photo");
                Row r = new Row(name, p.optString("number"));
                r.key = "person:" + name + photo;
                r.picture = () -> Art.person(this, name, photo, dp(56));
                arrange(r, people, i, () -> Store.saveList(this, "people", people), null);
            }
        }
        if (!canReadContacts()) {
            header("Your contacts");
            Row r = new Row("Show my contacts", "Tap here and choose Allow. They stay on this phone.");
            r.tap = () -> requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 1);
            rows.add(r);
            return;
        }
        header("Your contacts. Tap one to add it");
        for (Contact c : contacts) {
            if (!matches(c.name, c.type, c.number, query.matches(".*\\d.*") ? digits(c.number) : null)) continue;
            Row r = new Row(c.name, c.type + "  " + c.number);
            r.key = "person:" + c.name + c.photo;
            r.picture = () -> Art.person(this, c.name, c.photo, dp(56));
            r.checked = people.stream().anyMatch(p -> digits(p.optString("number")).equals(digits(c.number))
                    && p.optString("name").equals(c.name));
            r.tap = () -> {
                List<JSONObject> now = Store.list(this, "people");
                int before = now.size();
                if (!now.removeIf(p -> digits(p.optString("number")).equals(digits(c.number))
                        && p.optString("name").equals(c.name)))
                    now.add(Store.object("name", c.name, "number", c.number, "photo", c.photo == null ? "" : c.photo));
                Store.saveList(this, "people", now);
                keepPlace(now.size() - before);
            };
            rows.add(r);
        }
    }

    private void showWidgets() {
        AppWidgetManager mgr = AppWidgetManager.getInstance(this);
        List<JSONObject> mine = Store.list(this, "widgets");
        if (query.isEmpty() && !mine.isEmpty()) {
            header("On your home screen");
            for (int i = 0; i < mine.size(); i++) {
                JSONObject w = mine.get(i);
                AppWidgetProviderInfo info = mgr.getAppWidgetInfo(w.optInt("id"));
                String pkg = info == null ? "" : info.provider.getPackageName();
                Row r = new Row(info == null ? "(removed widget)" : info.loadLabel(getPackageManager()),
                        (info == null ? "" : appName(pkg) + "  ") + size(w.optInt("c", 4), w.optInt("r", 1)));
                r.key = "app:" + pkg;
                r.picture = () -> appIcon(pkg);
                arrange(r, mine, i, () -> Store.saveList(this, "widgets", mine), () -> resize(w));
            }
        }
        header("Add a widget");
        for (Map.Entry<String, List<AppWidgetProviderInfo>> e : widgets.entrySet()) {
            String app = e.getKey();
            List<AppWidgetProviderInfo> found = new ArrayList<>();
            for (AppWidgetProviderInfo i : e.getValue())
                if (matches(app, i.loadLabel(getPackageManager()))) found.add(i);
            if (found.isEmpty()) continue;
            String pkg = found.get(0).provider.getPackageName();
            boolean isOpen = open.contains(app);
            Row r = new Row(app, (found.size() == 1 ? "1 widget" : found.size() + " widgets")
                    + (isOpen ? "  \u25B2" : "  \u25BC"));
            r.key = "app:" + pkg;
            r.picture = () -> appIcon(pkg);
            r.tap = () -> { if (!open.remove(app)) open.add(app); show(); };
            rows.add(r);
            if (!isOpen) continue;
            for (AppWidgetProviderInfo i : found) {
                CharSequence about = i.loadDescription(this);
                Row w = new Row(i.loadLabel(getPackageManager()),
                        size(cols(i), rowsFor(i)) + (about == null ? "" : "\n" + about));
                w.key = "preview:" + i.provider.flattenToString();
                w.preview = i;
                w.tap = () -> add(i);
                rows.add(w);
            }
        }
    }

    private static String size(int c, int r) { return c + " wide, " + r + " tall"; }

    /** Adding or removing something changes the list above; stay on the row that was tapped. */
    private void keepPlace(int added) {
        int first = list.getFirstVisiblePosition();
        View top = list.getChildAt(0);
        int y = top == null ? 0 : top.getTop();
        int before = rows.size();
        show();
        list.setSelectionFromTop(Math.max(0, first + rows.size() - before), y);
    }

    private void header(String s) {
        Row r = new Row(s, null);
        r.header = true;
        rows.add(r);
    }

    private <T> void arrange(Row r, List<T> items, int at, Runnable save, Runnable resize) {
        if (resize != null) r.button("Size", "Change size of " + r.title, true, resize);
        r.button("\u25B2", "Move " + r.title + " up", at > 0,
                () -> { Collections.swap(items, at, at - 1); save.run(); keepPlace(0); });
        r.button("\u25BC", "Move " + r.title + " down", at < items.size() - 1,
                () -> { Collections.swap(items, at, at + 1); save.run(); keepPlace(0); });
        r.button("Remove", "Remove " + r.title, true, () -> {
            T gone = items.remove(at);
            if (what.equals(WIDGETS)) host.deleteAppWidgetId(((JSONObject) gone).optInt("id"));
            save.run();
            show();
        });
        rows.add(r);
    }

    // ---- drawing rows ----

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int i) { return false; }
        @Override public View getView(int i, View old, ViewGroup parent) { return view(rows.get(i)); }
    };

    private View view(Row r) {
        if (r.header) {
            TextView h = text(r.title, 16, accent);
            h.setPadding(dp(20), dp(20), dp(20), dp(6));
            return h;
        }
        LinearLayout all = new LinearLayout(this);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setPadding(dp(20), dp(10), dp(20), dp(10));
        if (r.inner) all.setPadding(dp(52), dp(8), dp(20), dp(8));
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        all.addView(line);

        if (r.preview != null) {
            all.setPadding(dp(36), dp(8), dp(20), dp(16));
            line.addView(preview(r), new LinearLayout.LayoutParams(dp(130), dp(110)));
        } else if (r.picture != null) {
            ImageView icon = new ImageView(this);
            picture(icon, r.key, r.picture);
            line.addView(icon, new LinearLayout.LayoutParams(dp(56), dp(56)));
        }

        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(r.picture == null && r.preview == null ? 0 : dp(16), 0, dp(8), 0);
        words.addView(text(r.title, 19, textColor));
        if (r.detail != null && !r.detail.isEmpty()) words.addView(text(r.detail, 15, quietColor));
        line.addView(words, new LinearLayout.LayoutParams(0, -2, 1));

        if (r.checked != null) {
            TextView mark = text(r.checked ? "\u2713" : what.equals(HIDDEN) || what.equals(ALL) ? "" : "+", 22, r.checked ? 0xFFFFFFFF : accent);
            mark.setGravity(Gravity.CENTER);
            mark.setIncludeFontPadding(false);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            if (r.checked) circle.setColor(0xFF3E6FE0);
            else circle.setStroke(dp(2), accent);
            mark.setBackground(circle);
            line.addView(mark, new LinearLayout.LayoutParams(dp(40), dp(40)));
            all.setContentDescription(r.title + (r.detail == null ? "" : ", " + r.detail)
                    + (r.checked ? ", " : ", not ") + (what.equals(HIDDEN) ? "hidden"
                    : what.equals(ALL) ? "selected" : what.equals(FOLDER) ? "in this folder" : "on your home screen"));
        }
        if (!r.buttons.isEmpty()) {
            LinearLayout bar = new LinearLayout(this);
            bar.setGravity(Gravity.END);
            for (Object[] b : r.buttons) {
                Button button = new Button(this, null, android.R.attr.borderlessButtonStyle);
                button.setText((String) b[0]);
                button.setAllCaps(false);
                button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                button.setTextColor(accent);
                button.setContentDescription((String) b[1]);
                button.setEnabled((boolean) b[2]);
                button.setAlpha((boolean) b[2] ? 1 : 0.3f);
                button.setMinWidth(dp(56));
                button.setMinimumWidth(dp(56));
                button.setPadding(dp(8), 0, dp(8), 0);
                button.setOnClickListener(v -> ((Runnable) b[3]).run());
                bar.addView(button, new LinearLayout.LayoutParams(-2, dp(50)));
            }
            all.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        }
        if (r.tap != null) {
            TypedValue ripple = new TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
            all.setBackgroundResource(ripple.resourceId);
            all.setOnClickListener(v -> r.tap.run());
        }
        if (r.hold != null) all.setOnLongClickListener(v -> { r.hold.run(); return true; });
        return all;
    }

    private void picture(ImageView into, String key, Supplier<Drawable> from) {
        Drawable ready = pictures.get(key);
        into.setTag(key);
        if (ready != null) { into.setImageDrawable(ready); return; }
        if (worker.isShutdown()) return;
        worker.execute(() -> {
            Drawable d = from.get();
            if (d == null) return;
            pictures.put(key, d);
            runOnUiThread(() -> { if (key.equals(into.getTag())) into.setImageDrawable(d); });
        });
    }

    /** The widget's own preview: a live layout or a picture, or else the app's icon. */
    private View preview(Row r) {
        FrameLayout box = new FrameLayout(this);
        GradientDrawable back = new GradientDrawable();
        back.setColor((textColor & 0x00FFFFFF) | 0x1F000000);
        back.setCornerRadius(dp(18));
        box.setBackground(back);
        box.setClipToOutline(true);
        box.setPadding(dp(8), dp(8), dp(8), dp(8));
        AppWidgetProviderInfo info = r.preview;
        if (info.previewImage == 0 && info.previewLayout != 0) {
            try {
                Parcel copy = Parcel.obtain();
                info.writeToParcel(copy, 0);
                copy.setDataPosition(0);
                AppWidgetProviderInfo sample = AppWidgetProviderInfo.CREATOR.createFromParcel(copy);
                copy.recycle();
                sample.initialLayout = info.previewLayout;
                AppWidgetHostView live = new AppWidgetHostView(getApplicationContext());
                live.setAppWidget(-1, sample);
                live.updateAppWidget(null);
                box.addView(live, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
                View cover = new View(this); // Taps add the widget; they do not press the sample.
                cover.setOnClickListener(v -> r.tap.run());
                box.addView(cover, new FrameLayout.LayoutParams(-1, -1));
                return box;
            } catch (RuntimeException e) { box.removeAllViews(); }
        }
        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        picture(image, r.key, () -> {
            Drawable d = null;
            try { d = info.loadPreviewImage(this, 0); } catch (RuntimeException ignored) { }
            return d != null ? d : appIcon(info.provider.getPackageName());
        });
        box.addView(image, new FrameLayout.LayoutParams(-1, -1));
        return box;
    }

    // ---- adding a widget ----

    private int cols(AppWidgetProviderInfo i) {
        int cell = getResources().getDisplayMetrics().widthPixels / 4;
        return Math.min(4, Math.max(1, (int) Math.ceil(i.minWidth / (double) cell)));
    }

    private int rowsFor(AppWidgetProviderInfo i) {
        return Math.min(4, Math.max(1, (int) Math.ceil(i.minHeight / getResources().getDisplayMetrics().density / 96)));
    }

    private void add(AppWidgetProviderInfo i) {
        widgetId = host.allocateAppWidgetId();
        if (AppWidgetManager.getInstance(this).bindAppWidgetIdIfAllowed(widgetId, i.provider)) setUp();
        else startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, i.provider), BIND_WIDGET);
    }

    private void setUp() {
        AppWidgetProviderInfo info = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId);
        if (info == null) { drop(); return; }
        if (info.configure == null) { keep(); return; }
        try {
            host.startAppWidgetConfigureActivityForResult(this, widgetId, 0, SET_UP_WIDGET, null);
        } catch (ActivityNotFoundException | SecurityException e) { keep(); }
    }

    private void keep() {
        AppWidgetProviderInfo info = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId);
        if (info == null) { drop(); return; }
        List<JSONObject> mine = Store.list(this, "widgets");
        mine.add(Store.object("id", widgetId, "c", cols(info), "r", rowsFor(info)));
        Store.saveList(this, "widgets", mine);
        widgetId = -1;
        show();
        list.setSelection(0);
        Toast.makeText(this, "Added to your home screen", Toast.LENGTH_LONG).show();
    }

    private void drop() {
        if (widgetId != -1) host.deleteAppWidgetId(widgetId);
        widgetId = -1;
    }

    private void resize(JSONObject w) {
        String[] labels = new String[16];
        for (int i = 0; i < 16; i++) labels[i] = size(i % 4 + 1, i / 4 + 1);
        new AlertDialog.Builder(this).setTitle("Widget size")
                .setSingleChoiceItems(labels, (w.optInt("r", 1) - 1) * 4 + w.optInt("c", 4) - 1, (d, i) -> {
                    List<JSONObject> mine = Store.list(this, "widgets");
                    mine.replaceAll(o -> o.optInt("id") != w.optInt("id") ? o
                            : Store.object("id", w.optInt("id"), "c", i % 4 + 1, "r", i / 4 + 1));
                    Store.saveList(this, "widgets", mine);
                    d.dismiss();
                    show();
                }).setNegativeButton("Cancel", null).show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        boolean ok = result == RESULT_OK;
        if (request == BIND_WIDGET) { if (ok) setUp(); else drop(); }
        if (request == SET_UP_WIDGET) { if (ok) keep(); else drop(); }
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (canReadContacts()) { loaded = false; load(); }
        else Toast.makeText(this, "Without that, contacts can't be shown here", Toast.LENGTH_LONG).show();
    }

    // ---- small helpers ----

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    private int color(int attr) {
        android.content.res.TypedArray a = obtainStyledAttributes(new int[]{attr});
        int c = a.getColor(0, 0xFF888888);
        a.recycle();
        return c;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
