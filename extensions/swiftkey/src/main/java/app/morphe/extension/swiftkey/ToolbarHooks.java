package app.morphe.extension.swiftkey;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.UserManager;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import org.json.JSONArray;
import org.json.JSONObject;

public final class ToolbarHooks {
    static final String PREFS = "swiftkey_clean_toolbar";
    private static final String TAG = "MorpheToolbar";
    private static WeakReference<View> currentToolbar = new WeakReference<>(null);
    private static Context application;
    private static int shownCapacity;
    /** The scroll settings each toolbar was laid out with. */
    private static final Map<View, String> layouts = new WeakHashMap<>();
    static final String KEY_SCROLL = "scroll", KEY_VISIBLE = "visible", KEY_PINNED = "pinned_left",
        KEY_PINNED_RIGHT = "pinned_right";
    /** Every item in the order of SwiftKey's drag panel, including the added shortcuts. */
    static final String KEY_PANEL_ORDER = "panel_order";
    private static final int HOLD_DELAY_MS = 400, REPEAT_MS = 90;
    private ToolbarHooks() {}

    static boolean scrolls(SharedPreferences preferences) {
        return preferences.getBoolean(KEY_SCROLL, true);
    }

    /** The chosen shortcuts, with the pinned one first when the toolbar scrolls. */
    private static List<Integer> order(SharedPreferences preferences) {
        List<Integer> order = ToolbarSelection.parse(preferences.getString("order", ""));
        if (!scrolls(preferences)) return order;
        int left = preferences.getInt(KEY_PINNED, -1);
        int right = preferences.getInt(KEY_PINNED_RIGHT, ToolbarSelection.MORE);
        return ToolbarSelection.withPinnedEnd(ToolbarSelection.withPinned(order, left), right == left ? -1 : right);
    }

    static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The "Reorder items" button opens SwiftKey's drag panel, with the toolbar as it is chosen now. */
    public static void bindEditor(View entry, View.OnClickListener originalListener) {
        entry.setOnClickListener(clicked -> {
            View toolbar = currentToolbar.get();
            if (toolbar != null) ToolbarBridge.refresh(toolbar);
            originalListener.onClick(clicked);
        });
    }

    /** The chosen toolbar, or null while SwiftKey's own order is in use or settings are locked. */
    private static SharedPreferences choice() {
        SharedPreferences preferences = stored();
        return preferences != null && preferences.getBoolean("enabled", false) ? preferences : null;
    }

    /** The toolbar settings, or null while they are locked (before the first unlock). */
    private static SharedPreferences stored() {
        try {
            if (application == null) {
                application = (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            }
            if (application == null) return null;
            UserManager userManager = (UserManager) application.getSystemService(Context.USER_SERVICE);
            if (userManager != null && !userManager.isUserUnlocked()) return null;
            return prefs(application);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not read the toolbar order", error);
            return null;
        }
    }

    private static int capacity(int width, float density) {
        return Math.max(2, (int) (width / (48f * density)));
    }

    /** Shortcuts beside More options; known once the toolbar was on screen. */
    private static int room() {
        SharedPreferences preferences = choice();
        if (preferences != null && scrolls(preferences)) return 1000;
        if (shownCapacity == 0) {
            DisplayMetrics metrics = application.getResources().getDisplayMetrics();
            return capacity(metrics.widthPixels, metrics.density) - 1;
        }
        return shownCapacity - 1;
    }

    private static List<Integer> ids(List<?> items) {
        List<Integer> ids = new ArrayList<>();
        for (Object item : items) ids.add(ToolbarBridge.itemId(item));
        return ids;
    }

    /**
     * SwiftKey splits its ordered items into toolbar and More options (xd0.c1.J). Puts the chosen ones
     * first and returns how many go in the toolbar, so the drag panel and the menu match the toolbar.
     */
    public static int arrange(ArrayList<Object> items, int count) {
        ToolbarEditActions.addTo(items);
        SharedPreferences settings = stored();
        if (settings != null) {
            List<Integer> saved = ToolbarSelection.parse(settings.getString(KEY_PANEL_ORDER, ""));
            if (!saved.isEmpty()) {
                ArrayList<Object> copy = new ArrayList<>(items);
                List<Integer> positions = ToolbarSelection.sortedPositions(ids(copy), saved);
                for (int i = 0; i < positions.size(); i++) items.set(i, copy.get(positions.get(i)));
            }
        }
        SharedPreferences preferences = choice();
        if (preferences == null) return count;
        List<Integer> ids = ids(items);
        List<Integer> shown = ToolbarSelection.shown(ids, order(preferences), room());
        if (shown.isEmpty()) return count;
        ArrayList<Object> first = new ArrayList<>();
        for (int id : shown) first.add(items.get(ids.indexOf(id)));
        items.removeAll(first);
        items.addAll(0, first);
        return first.size();
    }

    /** An item was dragged in SwiftKey's panel: these are all items in their new order. */
    public static void reordered(ArrayList<?> items) {
        SharedPreferences preferences = choice();
        SharedPreferences settings = stored();
        if (settings != null) {
            // SwiftKey keeps the order of its own items only; this keeps the added shortcuts' places too.
            settings.edit().putString(KEY_PANEL_ORDER, ToolbarSelection.encode(ids(items))).apply();
        }
        if (preferences == null) return;
        List<Integer> chosen = order(preferences);
        String order = ToolbarSelection.encode(ToolbarSelection.afterDrag(chosen, ids(items), room()));
        preferences.edit().putString("order", order).apply();
        Log.i(TAG, "toolbar order " + order);
    }

    public static ArrayList<Object> select(List<?> dynamic, List<?> fixed, List<?> overflow, View toolbar) {
        ArrayList<Object> original = new ArrayList<>(dynamic);
        original.addAll(fixed);
        UserManager userManager = (UserManager) toolbar.getContext().getSystemService(Context.USER_SERVICE);
        if (userManager != null && !userManager.isUserUnlocked()) return original;
        currentToolbar = new WeakReference<>(toolbar);
        LinkedHashMap<Integer, Object> available = new LinkedHashMap<>();
        for (List<?> source : new List<?>[]{dynamic, fixed, overflow}) {
            for (Object item : source) available.putIfAbsent(ToolbarBridge.itemId(item), item);
        }
        SharedPreferences preferences = prefs(toolbar.getContext());
        remember(preferences, available, dynamic);
        addEditShortcutsOnce(preferences);
        String layout = layout(preferences);
        if (!layout.equals(layouts.get(toolbar))) forgetRendered(toolbar);
        if (!preferences.getBoolean("enabled", false)) return original;
        int width = toolbar.getWidth();
        if (width <= 0) width = toolbar.getResources().getDisplayMetrics().widthPixels;
        int capacity = capacity(width, toolbar.getResources().getDisplayMetrics().density);
        if (scrolls(preferences)) {
            ArrayList<Object> all = ToolbarSelection.choose(available, order(preferences), 1000);
            return all.size() < 2 ? original : all;
        }
        if (capacity != shownCapacity) {
            // Items without room belong in More options, which SwiftKey fills in arrange().
            shownCapacity = capacity;
            refresh();
        }
        ArrayList<Object> selected = ToolbarSelection.choose(available, order(preferences), capacity);
        // The host's ConstraintSet chain rejects fewer than two views.
        return selected.size() < 2 ? original : selected;
    }

    private static void remember(SharedPreferences preferences, LinkedHashMap<Integer, Object> available,
                                 List<?> dynamic) {
        try {
            // Keep descriptors, never host item objects, keyboard context or typed text.
            LinkedHashMap<Integer, JSONObject> descriptors = new LinkedHashMap<>();
            JSONArray old = new JSONArray(preferences.getString("catalog", "[]"));
            for (int i = 0; i < old.length(); i++) {
                JSONObject item = old.getJSONObject(i);
                descriptors.put(item.getInt("id"), item);
            }
            for (int id : available.keySet()) {
                if (id == ToolbarSelection.MORE) continue;
                Object item = available.get(id);
                String label = ToolbarBridge.caption(item);
                if (label == null || label.isEmpty()) continue;
                descriptors.put(id, new JSONObject().put("id", id).put("label", label)
                    .put("icon", ToolbarBridge.icon(item)));
            }
            JSONArray catalog = new JSONArray();
            for (JSONObject descriptor : descriptors.values()) catalog.put(descriptor);
            String encoded = catalog.toString();
            SharedPreferences.Editor editor = preferences.edit();
            boolean changed = !encoded.equals(preferences.getString("catalog", "[]"));
            if (changed) editor.putString("catalog", encoded);
            if (!preferences.contains("order")) {
                List<Integer> ids = new ArrayList<>();
                for (Object item : dynamic) ids.add(ToolbarBridge.itemId(item));
                editor.putString("order", ToolbarSelection.encode(ids));
                changed = true;
            }
            if (changed) editor.apply();
        } catch (org.json.JSONException ignored) {
            preferences.edit().remove("catalog").apply();
        }
    }

    /** Puts new shortcuts on the chosen toolbar once, after the update that added them. */
    private static void addEditShortcutsOnce(SharedPreferences preferences) {
        addOnce(preferences, "added_clipboard_shortcuts", ToolbarEditActions.CUT, ToolbarEditActions.COPY,
            ToolbarEditActions.PASTE, ToolbarEditActions.SELECT_ALL);
        addOnce(preferences, "added_cursor_shortcuts", ToolbarEditActions.WORD_LEFT, ToolbarEditActions.CHAR_LEFT,
            ToolbarEditActions.CHAR_RIGHT, ToolbarEditActions.WORD_RIGHT);
    }

    private static void addOnce(SharedPreferences preferences, String key, int... ids) {
        if (preferences.getBoolean(key, false) || !preferences.contains("order")) return;
        List<Integer> order = new ArrayList<>(ToolbarSelection.parse(preferences.getString("order", "")));
        for (int id : ids) if (!order.contains(id)) order.add(id);
        preferences.edit().putString("order", ToolbarSelection.encode(order)).putBoolean(key, true).apply();
        Log.i(TAG, "added shortcuts to the toolbar: " + key);
    }

    private static String layout(SharedPreferences preferences) {
        return preferences.getBoolean("enabled", false) + "," + scrolls(preferences) + ","
            + preferences.getInt(KEY_VISIBLE, 0) + "," + preferences.getInt(KEY_PINNED, -1)
            + "," + preferences.getInt(KEY_PINNED_RIGHT, ToolbarSelection.MORE);
    }

    /** SwiftKey redraws the toolbar only when its items change; forgetting them redraws it now. */
    private static void forgetRendered(View toolbar) {
        try {
            for (Field field : toolbar.getClass().getDeclaredFields()) {
                if (field.getType() == List.class) {
                    field.setAccessible(true);
                    field.set(toolbar, new ArrayList<Integer>());
                }
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not redraw the toolbar", error);
        }
    }

    /**
     * SwiftKey has drawn the toolbar (Toolbar.g): its first children are the item views, in the order of
     * ids. Makes the held shortcuts repeat and, when chosen, lays the items out in a scrolling row.
     */
    public static void afterRender(View toolbar, List<?> ids) {
        try {
            ViewGroup host = (ViewGroup) toolbar;
            int count = ids.size();
            if (host.getChildCount() < count) return;
            View[] views = new View[count];
            int[] itemIds = new int[count];
            for (int i = 0; i < count; i++) {
                views[i] = host.getChildAt(i);
                itemIds[i] = ((Number) ids.get(i)).intValue();
                if (ToolbarEditActions.repeats(itemIds[i])) repeatWhileHeld(views[i], itemIds[i]);
            }
            SharedPreferences preferences = prefs(toolbar.getContext());
            layouts.put(toolbar, layout(preferences));
            if (!preferences.getBoolean("enabled", false) || !scrolls(preferences)) return;
            int padding = dimension(toolbar, "toolbar_horizontal_padding");
            int icon = dimension(toolbar, "toolbar_max_icon_size");
            if (icon <= 0) icon = Math.round(48 * toolbar.getResources().getDisplayMetrics().density);
            ToolbarStrip strip = new ToolbarStrip(toolbar.getContext(), padding, icon, preferences.getInt(KEY_VISIBLE, 0));
            int pinned = preferences.getInt(KEY_PINNED, -1);
            int pinnedRight = preferences.getInt(KEY_PINNED_RIGHT, ToolbarSelection.MORE);
            boolean leftPlaced = false, rightPlaced = false;
            View more = null;
            for (View view : views) host.removeView(view);
            for (int i = 0; i < count; i++) {
                if (itemIds[i] == pinned && !leftPlaced) { strip.pinStart(views[i]); leftPlaced = true; }
                else if (itemIds[i] == pinnedRight && !rightPlaced) { strip.pinEnd(views[i]); rightPlaced = true; }
                // More options closes the scrolling row unless it is pinned.
                else if (itemIds[i] == ToolbarSelection.MORE) more = views[i];
                else strip.add(views[i]);
            }
            if (more != null) strip.add(more);
            host.addView(strip, 0, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not lay out the scrolling toolbar", error);
        }
    }

    private static int dimension(View view, String name) {
        int id = view.getResources().getIdentifier(name, "dimen", "com.touchtype.swiftkey");
        if (id == 0) id = view.getResources().getIdentifier(name, "dimen", view.getContext().getPackageName());
        return id == 0 ? 0 : view.getResources().getDimensionPixelOffset(id);
    }

    /** Held, the shortcut runs again and again; a short tap stays SwiftKey's own click. */
    private static void repeatWhileHeld(View view, int id) {
        view.setOnTouchListener(new View.OnTouchListener() {
            private boolean repeated;
            private final Runnable tick = new Runnable() {
                @Override public void run() {
                    repeated = true;
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    ToolbarEditActions.perform(id);
                    view.postDelayed(this, REPEAT_MS);
                }
            };

            @Override public boolean onTouch(View touched, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        repeated = false;
                        view.removeCallbacks(tick);
                        view.postDelayed(tick, HOLD_DELAY_MS);
                        return false;
                    case MotionEvent.ACTION_UP:
                        view.removeCallbacks(tick);
                        if (!repeated) return false;
                        // Already done while held: no click on release.
                        view.cancelLongPress();
                        view.setPressed(false);
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        view.removeCallbacks(tick);
                        return false;
                    default:
                        return false;
                }
            }
        });
    }

    static void refresh() {
        View toolbar = currentToolbar.get();
        if (toolbar != null && toolbar.isAttachedToWindow()) toolbar.post(() -> ToolbarBridge.refresh(toolbar));
    }
}
