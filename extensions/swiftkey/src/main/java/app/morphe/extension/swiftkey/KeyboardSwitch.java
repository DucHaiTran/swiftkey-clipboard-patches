package app.morphe.extension.swiftkey;

import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.util.Log;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import java.util.ArrayList;
import java.util.List;

/** The toolbar shortcut that hands typing over to another installed keyboard, as in GboardSamsung. */
final class KeyboardSwitch {
    private static final String TAG = "MorpheToolbar";
    static final String KEY_TARGET = "switch_keyboard_target";
    /** GboardSamsung, under its default package name. */
    static final String DEFAULT_TARGET = "gboardsamsung.com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME";
    /** GboardSamsung under the other package names it is built with, tried after the default. */
    private static final String[] GBOARD_SAMSUNG = {DEFAULT_TARGET,
        "app.morphe.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME",
        "dev.jason.com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME"};

    private KeyboardSwitch() {}

    /** Keyboards turned on in system settings, other than this one: {id, label}. */
    static List<String[]> choices(Context context) {
        List<String[]> out = new ArrayList<>();
        try {
            InputMethodManager manager = context.getSystemService(InputMethodManager.class);
            if (manager == null) return out;
            for (InputMethodInfo info : manager.getEnabledInputMethodList()) {
                if (context.getPackageName().equals(info.getPackageName())) continue;
                CharSequence label = info.loadLabel(context.getPackageManager());
                out.add(new String[] {info.getId(), label == null || label.length() == 0 ? info.getId() : label.toString()});
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not list the keyboards", error);
        }
        return out;
    }

    static String readTarget(Context context) {
        String stored = ToolbarHooks.prefs(context).getString(KEY_TARGET, DEFAULT_TARGET);
        return stored == null || stored.isEmpty() ? DEFAULT_TARGET : stored;
    }

    static void writeTarget(Context context, String id) {
        ToolbarHooks.prefs(context).edit().putString(KEY_TARGET, id).apply();
    }

    /** The chosen keyboard when it is turned on, else GboardSamsung, else the first other keyboard. */
    static String resolveTarget(String wanted, List<String[]> enabled) {
        List<String> ids = new ArrayList<>();
        for (String[] choice : enabled) ids.add(choice[0]);
        if (ids.contains(wanted)) return wanted;
        for (String id : GBOARD_SAMSUNG) if (ids.contains(id)) return id;
        return ids.isEmpty() ? null : ids.get(0);
    }

    /** The label of a keyboard id, or the id when that keyboard is not turned on. */
    static String label(String id, List<String[]> enabled) {
        for (String[] choice : enabled) if (choice[0].equals(id)) return choice[1];
        return id;
    }

    static void switchKeyboard(InputMethodService service) {
        if (service == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return;
        String target = resolveTarget(readTarget(service), choices(service));
        Log.i(TAG, "switch keyboard to " + target);
        try {
            if (target != null) service.switchInputMethod(target);
            else service.switchToNextInputMethod(false);
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not switch the keyboard", error);
        }
    }
}
