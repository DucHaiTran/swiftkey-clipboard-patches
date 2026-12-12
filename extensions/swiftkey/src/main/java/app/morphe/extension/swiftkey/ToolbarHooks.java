package app.morphe.extension.swiftkey;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.UserManager;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.View;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public final class ToolbarHooks {
    static final String PREFS = "swiftkey_clean_toolbar";
    private static final String TAG = "MorpheToolbar";
    private static WeakReference<View> currentToolbar = new WeakReference<>(null);
    private static Context application;
    private static int shownCapacity;
    private ToolbarHooks() {}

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
        try {
            if (application == null) {
                application = (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            }
            if (application == null) return null;
            UserManager userManager = (UserManager) application.getSystemService(Context.USER_SERVICE);
            if (userManager != null && !userManager.isUserUnlocked()) return null;
            SharedPreferences preferences = prefs(application);
            return preferences.getBoolean("enabled", false) ? preferences : null;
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
        SharedPreferences preferences = choice();
        if (preferences == null) return count;
        List<Integer> ids = ids(items);
        List<Integer> shown = ToolbarSelection.shown(ids, ToolbarSelection.parse(preferences.getString("order", "")), room());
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
        if (preferences == null) return;
        List<Integer> chosen = ToolbarSelection.parse(preferences.getString("order", ""));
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
        if (!preferences.getBoolean("enabled", false)) return original;
        int width = toolbar.getWidth();
        if (width <= 0) width = toolbar.getResources().getDisplayMetrics().widthPixels;
        int capacity = capacity(width, toolbar.getResources().getDisplayMetrics().density);
        if (capacity != shownCapacity) {
            // Items without room belong in More options, which SwiftKey fills in arrange().
            shownCapacity = capacity;
            refresh();
        }
        ArrayList<Object> selected = ToolbarSelection.choose(available,
            ToolbarSelection.parse(preferences.getString("order", "")), capacity);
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

    static void refresh() {
        View toolbar = currentToolbar.get();
        if (toolbar != null && toolbar.isAttachedToWindow()) toolbar.post(() -> ToolbarBridge.refresh(toolbar));
    }
}
