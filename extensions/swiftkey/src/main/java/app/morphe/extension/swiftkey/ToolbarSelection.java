package app.morphe.extension.swiftkey;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Host-independent selection rules, including the native layout's two-item minimum. */
public final class ToolbarSelection {
    public static final int MORE = 16;
    private ToolbarSelection() {}

    public static List<Integer> parse(String value) {
        LinkedHashSet<Integer> result = new LinkedHashSet<>();
        for (String token : value.split(",")) {
            try {
                int id = Integer.parseInt(token.trim());
                if (id >= 0 && id != MORE) result.add(id);
            } catch (NumberFormatException ignored) { /* Discard damaged/obsolete entries. */ }
        }
        return new ArrayList<>(result);
    }

    public static String encode(List<Integer> ids) {
        StringBuilder result = new StringBuilder();
        for (int id : new LinkedHashSet<>(ids)) {
            if (id < 0 || id == MORE) continue;
            if (result.length() > 0) result.append(',');
            result.append(id);
        }
        return result.toString();
    }

    /** The requested items that are available, as many as fit. At least one while any is available. */
    static List<Integer> shown(List<Integer> available, List<Integer> requested, int room) {
        List<Integer> result = new ArrayList<>();
        for (int id : new LinkedHashSet<>(requested)) {
            if (id != MORE && available.contains(id) && result.size() < Math.max(1, room)) result.add(id);
        }
        if (result.isEmpty()) {
            if (available.contains(0)) result.add(0);
            else for (int id : available) if (id != MORE) { result.add(id); break; }
        }
        return result;
    }

    /**
     * The toolbar after SwiftKey's drag panel changed it: the first items of its new order. Chosen items
     * the panel did not show in the toolbar (unavailable now, or without room) keep their place.
     */
    static List<Integer> afterDrag(List<Integer> chosen, List<Integer> nativeOrder, int room) {
        List<Integer> before = shown(nativeOrder, chosen, room);
        List<Integer> result = new ArrayList<>();
        for (int id : nativeOrder) if (id != MORE && result.size() < before.size()) result.add(id);
        for (int i = 0; i < chosen.size(); i++) {
            int id = chosen.get(i);
            if (!before.contains(id) && !result.contains(id)) result.add(Math.min(i, result.size()), id);
        }
        return result;
    }

    /**
     * Positions of the items in the order last saved by SwiftKey's drag panel, which SwiftKey itself
     * forgets for the added shortcuts. Items the saved order does not know keep their order, after it.
     */
    static List<Integer> sortedPositions(List<Integer> ids, List<Integer> saved) {
        List<Integer> known = new ArrayList<>(), unknown = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) (saved.contains(ids.get(i)) ? known : unknown).add(i);
        known.sort((a, b) -> Integer.compare(saved.indexOf(ids.get(a)), saved.indexOf(ids.get(b))));
        known.addAll(unknown);
        return known;
    }

    /** The chosen shortcuts with the one pinned to the left edge first. */
    static List<Integer> withPinned(List<Integer> order, int pinned) {
        if (pinned < 0 || pinned == MORE) return order;
        List<Integer> result = new ArrayList<>();
        result.add(pinned);
        for (int id : order) if (id != pinned) result.add(id);
        return result;
    }

    /** The chosen shortcuts with the one pinned to the right edge included, last when it was not chosen. */
    static List<Integer> withPinnedEnd(List<Integer> order, int pinned) {
        if (pinned < 0 || pinned == MORE || order.contains(pinned)) return order;
        List<Integer> result = new ArrayList<>(order);
        result.add(pinned);
        return result;
    }

    public static <T> ArrayList<T> choose(Map<Integer, T> available, List<Integer> requested, int capacity) {
        ArrayList<T> result = new ArrayList<>();
        int dynamicCapacity = Math.max(1, capacity - (available.containsKey(MORE) ? 1 : 0));
        for (int id : new LinkedHashSet<>(requested)) {
            if (id != MORE && available.containsKey(id) && result.size() < dynamicCapacity) {
                result.add(available.get(id));
            }
        }
        // A selected feature may be unavailable for the current field or app state.
        if (result.isEmpty()) {
            if (available.containsKey(0)) result.add(available.get(0));
            else for (int id : available.keySet()) {
                if (id != MORE) { result.add(available.get(id)); break; }
            }
        }
        if (available.containsKey(MORE)) result.add(available.get(MORE));
        return result;
    }
}
