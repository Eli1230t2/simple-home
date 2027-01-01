package io.github.eli1230t2.simplehome;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.UserHandle;
import android.text.TextUtils;
import android.util.SizeF;
import android.util.TypedValue;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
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
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The home screen: one page that scrolls up and down. */
public class HomeActivity extends Activity {
    static final int HOST_ID = 1;
    private static final int WIDGET_ROW_DP = 96;

    private AppWidgetHost host;
    private LauncherApps launcherApps;
    private ScrollView scroll;
    private LinearLayout page;
    private TextView weather;
    private String pendingCall;
    private FrameLayout root;
    private View bar;
    private Dialog folder;
    private boolean overFolder;
    private Set<String> selected; // null unless several apps are being chosen

    private static final String DRAG_TYPE = "application/x-simple-home-app";
    private final List<View> tiles = new ArrayList<>();
    private String dragged;       // what is being dragged, or null
    private boolean dragMoved;
    private float dragX, dragY, dragStartX, dragStartY;
    private View dropMark;
    private boolean pullArmed;
    private float pullX, pullY;

    private final LauncherApps.Callback appChanges = new LauncherApps.Callback() {
        @Override public void onShortcutsChanged(String p, List<ShortcutInfo> s, UserHandle u) { build(); }
        @Override public void onPackageRemoved(String p, UserHandle u) { build(); }
        @Override public void onPackageAdded(String p, UserHandle u) { addNewApp(p); build(); }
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
        root = new FrameLayout(this);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        root.setOnDragListener((v, e) -> onDrag(e));
        setContentView(root);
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
        closeFolder();
        selected = null;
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
        closeFolder();
        stopSelecting();
        if (on("homeTop", true)) scroll.smoothScrollTo(0, 0);
    }

    /** Back does nothing here: there is nowhere to go back to. */
    @Override public void onBackPressed() { stopSelecting(); }

    // ---- page ----

    private void build() {
        page.removeAllViews();
        showBar();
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
        if (on("allApps", true))
            addQuietLink("All apps", () -> PickActivity.open(this, PickActivity.ALL));
        addQuietLink("Home screen settings", () -> startActivity(new Intent(this, SettingsActivity.class)));
    }

    private void addQuietLink(String label, Runnable open) {
        TextView link = text(label, 14, false);
        link.setAlpha(on("faintLink", true) ? 0.65f : 1);
        link.setGravity(Gravity.CENTER);
        link.setPadding(0, dp(16), 0, dp(16));
        link.setOnClickListener(v -> { buzz(v); open.run(); });
        page.addView(link, new LinearLayout.LayoutParams(-1, -2));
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

            ImageView face = new ImageView(this);
            face.setImageDrawable(Art.person(this, name, people.get(i).optString("photo"), dp(56)));
            row.addView(face, new LinearLayout.LayoutParams(dp(56), dp(56)));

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
        tiles.clear();
        int cols = size("cols", 4);
        LinearLayout row = null;
        int n = 0;
        for (String entry : Store.apps(this)) {
            View tile = tile(entry, cols, null);
            if (tile == null) continue;
            if (n++ % cols == 0) {
                row = new LinearLayout(this);
                row.setWeightSum(cols);
                page.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            row.addView(tile, new LinearLayout.LayoutParams(0, -2, 1));
        }
    }

    /** One app, shortcut or folder. "inside" is the open folder it is shown in, or null on the page. */
    private View tile(String entry, int cols, Folders.Folder inside) {
        if (!Entries.exists(this, entry)) return null;
        String name = Entries.name(this, entry);
        int count = on("badges", true) ? Entries.badges(this, entry) : 0;
        boolean selecting = selected != null && inside == null;

        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(dp(2), dp(12), dp(2), dp(10));

        float cell = getResources().getDisplayMetrics().widthPixels / (float) cols - dp(24);
        int wanted = inside != null ? size("folderIcon", 74) : size("icon", cols == 3 ? 74 : 60);
        int size = Math.min(dp(wanted), (int) cell);
        FrameLayout frame = new FrameLayout(this);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Entries.icon(this, entry));
        frame.addView(icon, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        if (selecting) frame.addView(mark(selected.contains(entry) ? "\u2713" : "",
                selected.contains(entry) ? 0xFF3E6FE0 : 0x99000000, dp(28)),
                new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP | Gravity.START));
        else if (count > 0) frame.addView(mark(count > 99 ? "99+" : String.valueOf(count), 0xFFE5452F, dp(24)),
                new FrameLayout.LayoutParams(-2, dp(24), Gravity.TOP | Gravity.END));
        tile.addView(frame, new LinearLayout.LayoutParams(size + dp(12), size + dp(6)));

        int sp = size("labelSize", cols == 3 ? 16 : 13);
        TextView label = text(name, sp, false);
        // Names use up to two lines, and shrink before they are cut off.
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        label.setIncludeFontPadding(false);
        label.setMaxLines(name.trim().contains(" ") ? 2 : 1);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setAutoSizeTextTypeUniformWithConfiguration(9, sp, 1, TypedValue.COMPLEX_UNIT_SP);
        float line = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp * 2.5f,
                getResources().getDisplayMetrics());
        LinearLayout.LayoutParams labelSize = new LinearLayout.LayoutParams(-1, Math.round(line));
        labelSize.topMargin = dp(4);
        if (on("labels", true)) tile.addView(label, labelSize);

        tile.setContentDescription(name + (Folders.is(entry) ? " folder" : "")
                + (selecting ? (selected.contains(entry) ? ", selected" : ", not selected")
                : count > 0 ? ", " + count + " new" : ""));
        tile.setOnClickListener(v -> {
            buzz(v);
            if (selecting) {
                if (!selected.remove(entry)) selected.add(entry);
                build();
                return;
            }
            if (Folders.is(entry)) { openFolder(Folders.id(entry)); return; }
            try {
                Entries.open(this, entry);
                closeFolder();
            } catch (RuntimeException e) {
                Toast.makeText(this, "That could not be opened", Toast.LENGTH_LONG).show();
            }
        });
        // While locked there is nothing to hold for, so a slow press still opens the app.
        if (!on("lock", false) && !selecting)
            tile.setOnLongClickListener(v -> {
                // Holding and letting go opens the menu. Holding and moving drags it.
                if (inside != null || !startDrag(v, entry)) options(entry, inside);
                return true;
            });
        if (inside == null) {
            tile.setTag(entry);
            tiles.add(tile);
            if (entry.equals(dragged)) tile.setAlpha(0.3f);
        }
        return tile;
    }

    private TextView mark(String s, int color, int height) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(height);
        t.setPadding(dp(6), 0, dp(6), 0);
        GradientDrawable dot = new GradientDrawable();
        dot.setColor(color);
        dot.setCornerRadius(height / 2f);
        if (selected != null) dot.setStroke(dp(2), Color.WHITE);
        t.setBackground(dot);
        return t;
    }

    // ---- folders, and holding an app ----

    private void openFolder(String id) {
        closeFolder();
        Folders.Folder f = Folders.get(this, id);
        if (f == null) return;
        overFolder = true; // White text, whatever the page uses: the folder's background is dark.
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        column.setPadding(dp(14), dp(56), dp(14), dp(56));
        column.setOnClickListener(v -> closeFolder());
        TextView title = text(f.name, 32, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, dp(18));
        column.addView(title);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(6), dp(12), dp(6), dp(12));
        panel.setClickable(true);
        GradientDrawable back = new GradientDrawable();
        back.setColor(0xFF303136);
        back.setCornerRadius(dp(30));
        panel.setBackground(back);
        int across = Math.max(2, Math.min(4, size("folderCols", 3)));
        LinearLayout row = null;
        int n = 0;
        for (String entry : f.apps) {
            View tile = tile(entry, across, f);
            if (tile == null) continue;
            if (n++ % across == 0) {
                row = new LinearLayout(this);
                row.setWeightSum(across);
                panel.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            row.addView(tile, new LinearLayout.LayoutParams(0, -2, 1));
        }
        if (n == 0) {
            TextView empty = text("Nothing in here yet", 20, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(30), 0, dp(30));
            panel.addView(empty);
        }
        column.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        TextView close = text("Close", 20, true);
        close.setGravity(Gravity.CENTER);
        close.setPadding(dp(40), dp(18), dp(40), dp(18));
        close.setOnClickListener(v -> closeFolder());
        column.addView(close);
        overFolder = false;

        ScrollView all = new ScrollView(this);
        all.setFillViewport(true);
        all.addView(column);
        folder = new Dialog(this, R.style.Folder);
        folder.setContentView(all);
        folder.show();
    }

    private void closeFolder() {
        if (folder != null) folder.dismiss();
        folder = null;
    }

    private void options(String entry, Folders.Folder inside) {
        Runnable refresh = () -> { closeFolder(); build(); };
        if (Folders.is(entry)) {
            Folders.Folder f = Folders.get(this, Folders.id(entry));
            if (f != null) Menus.folder(this, f, refresh).add("Select apps", () -> select(entry)).show();
            return;
        }
        Menus.Menu m = new Menus.Menu(this, Entries.name(this, entry));
        if (inside != null) {
            m.add("Move out of " + inside.name, () -> { Folders.takeOut(this, inside, entry, true); refresh.run(); });
            m.add("Remove from " + inside.name, () -> { Folders.takeOut(this, inside, entry, false); refresh.run(); });
        } else {
            m.add("Add to folder", () -> Menus.addToFolder(this, List.of(entry), true, refresh));
            m.add("Select apps", () -> select(entry));
            m.add("Remove from home screen", () -> removeFromHome(List.of(entry)));
        }
        m.add("App info", () -> Menus.appInfo(this, Entries.pkg(entry)));
        m.show();
    }

    private boolean startDrag(View tile, String entry) {
        ClipData nothing = new ClipData("app", new String[]{DRAG_TYPE}, new ClipData.Item(""));
        dragMoved = false;
        dragStartX = -1;
        dragged = entry;
        if (tile.startDragAndDrop(nothing, new View.DragShadowBuilder(tile), entry, 0)) {
            tile.setAlpha(0.3f);
            return true;
        }
        dragged = null;
        return false;
    }

    private boolean onDrag(DragEvent e) {
        if (dragged == null || e.getLocalState() != dragged) return false;
        switch (e.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                root.post(edgeScroll);
                return true;
            case DragEvent.ACTION_DRAG_LOCATION:
                dragX = e.getX();
                dragY = e.getY();
                if (dragStartX < 0) { dragStartX = dragX; dragStartY = dragY; }
                if (Math.hypot(dragX - dragStartX, dragY - dragStartY) > dp(24)) dragMoved = true;
                if (dragMoved) showDropMark();
                return true;
            case DragEvent.ACTION_DROP:
                String entry = dragged;
                boolean moved = dragMoved;
                dragX = e.getX();
                dragY = e.getY();
                endDrag();
                if (moved) drop(entry); else options(entry, null);
                return true;
            case DragEvent.ACTION_DRAG_ENDED:
                if (dragged != null) { endDrag(); build(); }
                return true;
            default:
                return true;
        }
    }

    private void endDrag() {
        dragged = null;
        root.removeCallbacks(edgeScroll);
        if (dropMark != null) root.removeView(dropMark);
        dropMark = null;
        for (View t : tiles) t.setAlpha(1);
    }

    /** Scrolls the page while something is held near the top or bottom edge. */
    private final Runnable edgeScroll = new Runnable() {
        @Override public void run() {
            if (dragged == null) return;
            int h = root.getHeight();
            if (dragMoved && dragY < h * 0.14f) scroll.scrollBy(0, -dp(9));
            else if (dragMoved && dragY > h * 0.86f) scroll.scrollBy(0, dp(9));
            if (dragMoved) showDropMark();
            root.postDelayed(this, 16);
        }
    };

    private View tileAtFinger() {
        int[] at = new int[2], origin = new int[2];
        root.getLocationInWindow(origin);
        for (View t : tiles) {
            t.getLocationInWindow(at);
            float x = dragX + origin[0] - at[0], y = dragY + origin[1] - at[1];
            if (x >= 0 && y >= 0 && x < t.getWidth() && y < t.getHeight()) return t;
        }
        return null;
    }

    /** Where on a tile the finger is: -1 before it, 0 on it (makes a folder), 1 after it. */
    private int side(View tile, String moving) {
        int[] at = new int[2], origin = new int[2];
        tile.getLocationInWindow(at);
        root.getLocationInWindow(origin);
        float x = (dragX + origin[0] - at[0]) / tile.getWidth();
        if (Folders.is(moving)) return x < 0.5f ? -1 : 1;
        return x < 0.28f ? -1 : x > 0.72f ? 1 : 0;
    }

    /** A line where the app would go, or a box around the app it would share a folder with. */
    private void showDropMark() {
        View t = tileAtFinger();
        if (dropMark != null) root.removeView(dropMark);
        dropMark = null;
        if (t == null || dragged.equals(t.getTag())) return;
        int side = side(t, dragged);
        int[] at = new int[2], origin = new int[2];
        t.getLocationInWindow(at);
        root.getLocationInWindow(origin);
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(side == 0 ? 22 : 3));
        if (side == 0) { shape.setColor(0x40FFFFFF); shape.setStroke(dp(3), Color.WHITE); }
        else shape.setColor(Color.WHITE);
        dropMark = new View(this);
        dropMark.setBackground(shape);
        int width = side == 0 ? t.getWidth() : dp(6);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(width, t.getHeight());
        p.leftMargin = at[0] - origin[0] + (side == 1 ? t.getWidth() - width / 2 : side == -1 ? -width / 2 : 0);
        p.leftMargin = Math.max(0, Math.min(root.getWidth() - width, p.leftMargin));
        p.topMargin = at[1] - origin[1];
        root.addView(dropMark, p);
    }

    private void drop(String entry) {
        View t = tileAtFinger();
        String target = t == null ? null : (String) t.getTag();
        if (target == null || target.equals(entry)) { build(); return; }
        int side = side(t, entry);
        if (side == 0) {
            if (Folders.is(target)) {
                Folders.Folder f = Folders.get(this, Folders.id(target));
                if (f != null) Folders.add(this, f, List.of(entry));
                build();
            } else {
                build();
                Menus.askName(this, "Name of the folder", "", name -> {
                    Folders.create(this, name, List.of(target, entry), true);
                    build();
                });
            }
            return;
        }
        List<String> now = Store.apps(this);
        now.remove(entry);
        int at = now.indexOf(target);
        now.add(at < 0 ? now.size() : side < 0 ? at : at + 1, entry);
        Store.saveApps(this, now);
        build();
    }

    // ---- notifications, and new apps ----

    /** Pulling down from the top of the page opens the notifications, like on other home screens. */
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pullArmed = on("swipeDown", true) && scroll.getScrollY() == 0 && selected == null && dragged == null;
                pullX = e.getX();
                pullY = e.getY();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                pullArmed = false;
                break;
            case MotionEvent.ACTION_MOVE:
                float down = e.getY() - pullY, across = Math.abs(e.getX() - pullX);
                if (scroll.getScrollY() > 0 || dragged != null || down < -dp(8)) pullArmed = false;
                if (pullArmed && down > dp(72) && down > across * 2) {
                    pullArmed = false;
                    MotionEvent cancel = MotionEvent.obtain(e);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    openNotifications();
                    return true;
                }
                break;
        }
        return super.dispatchTouchEvent(e);
    }

    @SuppressWarnings({"WrongConstant", "PrivateApi"})
    private void openNotifications() {
        try {
            Object bar = getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(bar);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Some phones do not allow it. Swiping from the very top of the screen still works.
        }
    }

    private void addNewApp(String pkg) {
        if (!on("addNew", false)) return;
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch == null || launch.getComponent() == null) return;
        String entry = launch.getComponent().flattenToString();
        if (Store.everything(this).contains(entry)) return;
        List<String> now = Store.apps(this);
        now.add(entry);
        Store.saveApps(this, now);
    }

    private void removeFromHome(Collection<String> entries) {
        List<String> now = Store.apps(this);
        now.removeAll(entries);
        Store.saveApps(this, now);
        build();
    }

    private void select(String first) {
        selected = new LinkedHashSet<>();
        selected.add(first);
        build();
    }

    private void stopSelecting() {
        if (selected == null) return;
        selected = null;
        build();
    }

    private void showBar() {
        if (bar != null) root.removeView(bar);
        bar = null;
        if (selected == null) return;
        List<String> picked = new ArrayList<>(selected);
        bar = Menus.bar(this, picked.size(), this::stopSelecting,
                "Add to folder", () -> Menus.addToFolder(this, picked, true, this::stopSelecting),
                "Remove", () -> { selected = null; removeFromHome(picked); }, null, null);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        p.setMargins(dp(10), 0, dp(10), scroll.getPaddingBottom() + dp(10));
        root.addView(bar, p);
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
        boolean dark = on("darkText", false) && !overFolder;
        t.setTextColor(dark ? 0xFF111111 : Color.WHITE);
        if (on("shadow", true)) t.setShadowLayer(dp(3), 0, dp(1), dark ? 0x99FFFFFF : 0x99000000);
        t.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
