package app.morphe.extension.swiftkey;

import java.util.ArrayList;
import java.util.List;

/** The order of the keyboard's rows while the voice bar is open. */
final class KeyboardRows {
    private KeyboardRows() {}

    /** SwiftKey uses one list for all rows, or two: the toolbar's, and the one with the voice bar above it. */
    static List<Integer> arrange(List<Integer> rows, List<Integer> shown, int toolbar, int voiceBar) {
        if (toolbar == 0 || voiceBar == 0 || !shown.contains(toolbar) || !shown.contains(voiceBar)) return rows;
        if (!rows.contains(toolbar) && !rows.contains(voiceBar)) return rows;
        List<Integer> result = new ArrayList<>(rows);
        result.remove((Integer) voiceBar);
        int at = result.indexOf(toolbar);
        if (at >= 0) result.add(at + 1, voiceBar);
        return result;
    }
}
