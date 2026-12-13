package app.morphe.extension.swiftkey;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.UserManager;
import android.util.Base64;
import android.util.Log;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The keyboard settings a build starts with. They are exported from one phone
 * ({@link SettingsExportReceiver}), kept in the patch project and applied on a new device before
 * SwiftKey reads its settings. A setting that already has a value on the device is never changed.
 */
public final class DefaultSettings {
    private static final String TAG = "MorpheDefaults";
    private static final String STATE = "morphe_default_settings";
    private static final String KEY_APPLIED = "applied";
    /** SwiftKey's own settings file, named after the (renamed) package. */
    static final String MAIN = "main";

    /**
     * What is exported and applied, per settings file. Accounts, consents, the Mac pairing, typing
     * data, counters and keyboard sizes (which fit one screen only) are left out on purpose.
     */
    static final Map<String, String[]> KEYS = new LinkedHashMap<>();
    static {
        KEYS.put(MAIN, new String[]{
            // Look and layout
            "pref_keyboard_theme_key", "pref_keyboard_show_number_row",
            "pref_number_display_key", "pref_should_always_show_top_text", "pref_keyboard_show_all_accents",
            "pref_arrows_key", "pref_key_press_popup_key", "pref_large_key_text", "pref_display_url_specific_keys",
            "pref_keyboard_use_pc_layout_key", "long_press_timeout",
            // Sound and vibration
            "pref_sound_feedback_on_key", "pref_sound_feedback_slider_key", "pref_keypress_sound_profile_key",
            "pref_system_vibration_key", "pref_vibrate_on_key", "pref_vibration_slider_key",
            // Typing
            "pref_typing_style_autocomplete", "pref_undo_autocorrect_on_backspace", "pref_auto_insert_key",
            "pref_quick_period_key", "pref_auto_caps", "pref_auto_space", "pref_cursor_control",
            "pref_quick_delete_key", "pref_quick_character_key", "pref_flow_switch_key", "pref_flow_gestures_key",
            "pref_swipe_up_key", "pref_swipe_down_key", "pref_should_autospace_after_flow",
            "pref_transliteration_enabled_key", "pref_flick_cycle_mode_key", "pref_editor_enabled_key",
            "pref_editor_candidate_enabled_key", "pref_handwriting_timeout_key",
            // Physical keyboard
            "pref_hardkb_typing_style_autocomplete", "pref_hardkb_auto_insert_key", "pref_hardkb_auto_caps_key",
            "pref_hardkb_punc_completion_key", "pref_hardkb_smart_punc_key", "pref_override_show_soft_kb_user",
            // Emoji, clipboard, voice, translator
            "pref_predict_emoji_key", "pref_dedicated_emoji_key", "pref_adaptive_imegokey_key", "pref_key_emoji_font",
            "clipboard_is_enabled", "clipboard_single_column_enabled", "pref_voice_enabled",
            "pref_multimodal_enabled", "pref_whisper_voice_typing_enabled", "pref_bing_suggestions_bar_enabled",
            "pref_compact_mode_enabled", "pref_bing_recommender_history_enabled",
            "translator_recently_used_language_list", "translator_most_recently_selected_languages",
        });
        KEYS.put(ToolbarHooks.PREFS, new String[]{"enabled", "order", KeyboardSwitch.KEY_TARGET,
            ToolbarHooks.KEY_SCROLL, ToolbarHooks.KEY_VISIBLE, ToolbarHooks.KEY_PINNED,
            ToolbarHooks.KEY_PINNED_RIGHT, ToolbarHooks.KEY_PANEL_ORDER});
        KEYS.put(VoiceTypingHooks.PREFS, new String[]{VoiceTypingHooks.KEY_STOP_AFTER_SEND,
            VoiceTypingHooks.KEY_SPOKEN_PUNCTUATION, VoiceTypingHooks.KEY_PUNCTUATION_DELAY,
            VoiceTypingHooks.KEY_TOOLBAR, VoiceTypingHooks.KEY_AUTO_CAPITALIZE, VoiceTypingHooks.KEY_PUNCTUATION_RULES});
    }

    /** The layout chosen for each typing language, such as "vi_VN_layout". */
    private static final Pattern LANGUAGE_LAYOUT = Pattern.compile("[a-z]{2,3}(_[A-Za-z]{2,4})*_layout");

    private DefaultSettings() {}

    /** The listed keys of a file, with the layout keys of whichever languages are among the candidates. */
    private static Set<String> keys(String file, Iterable<String> candidates) {
        Set<String> keys = new LinkedHashSet<>(Arrays.asList(KEYS.get(file)));
        if (MAIN.equals(file)) for (String key : candidates) if (LANGUAGE_LAYOUT.matcher(key).matches()) keys.add(key);
        return keys;
    }

    /** Replaced by the patch with the exported settings (Base64 of UTF-8 JSON). */
    static String bundled() { return ""; }

    private static SharedPreferences prefs(Context context, String file) {
        return context.getSharedPreferences(MAIN.equals(file) ? context.getPackageName() + "_preferences" : file,
            Context.MODE_PRIVATE);
    }

    /** SwiftKeyApplication.attachBaseContext, before anything reads the settings. */
    public static void apply(Context context) {
        try {
            if (Build.VERSION.SDK_INT >= 28 && !context.getPackageName().equals(Application.getProcessName())) return;
            // Before the first unlock the settings cannot be read; the next start applies them.
            UserManager users = (UserManager) context.getSystemService(Context.USER_SERVICE);
            if (users != null && !users.isUserUnlocked()) return;
            apply(context, bundled());
        } catch (RuntimeException | JSONException error) {
            Log.w(TAG, "Could not apply the default settings", error);
        }
    }

    static int apply(Context context, String encoded) throws JSONException {
        if (encoded.isEmpty()) return 0;
        SharedPreferences state = context.getSharedPreferences(STATE, Context.MODE_PRIVATE);
        String version = Integer.toHexString(encoded.hashCode());
        if (version.equals(state.getString(KEY_APPLIED, null))) return 0;
        JSONObject files = new JSONObject(new String(Base64.decode(encoded, Base64.DEFAULT), StandardCharsets.UTF_8));
        int applied = 0;
        for (String file : KEYS.keySet()) {
            JSONObject values = files.optJSONObject(file);
            if (values == null) continue;
            SharedPreferences preferences = prefs(context, file);
            // The toolbar hook stores SwiftKey's own order by itself; only "enabled" is a choice.
            boolean replace = ToolbarHooks.PREFS.equals(file) && !preferences.contains("enabled");
            SharedPreferences.Editor editor = preferences.edit();
            for (String key : keys(file, values::keys)) {
                if (!values.has(key) || (preferences.contains(key) && !replace)) continue;
                if (put(editor, key, values.get(key))) applied++;
            }
            editor.apply();
        }
        state.edit().putString(KEY_APPLIED, version).apply();
        Log.i(TAG, applied + " default settings applied");
        return applied;
    }

    private static boolean put(SharedPreferences.Editor editor, String key, Object value) throws JSONException {
        if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
        else if (value instanceof Integer) editor.putInt(key, (Integer) value);
        else if (value instanceof String) editor.putString(key, (String) value);
        else if (value instanceof JSONObject && ((JSONObject) value).has("long"))
            editor.putLong(key, ((JSONObject) value).getLong("long"));
        else if (value instanceof JSONObject && ((JSONObject) value).has("float"))
            editor.putFloat(key, (float) ((JSONObject) value).getDouble("float"));
        else return false;
        return true;
    }

    /**
     * This device's choices as JSON. "unlisted" has only the names of SwiftKey's other stored keys,
     * and "languages" the enabled typing languages; neither is applied anywhere.
     */
    static JSONObject export(Context context) throws JSONException {
        JSONObject files = new JSONObject();
        for (String file : KEYS.keySet()) {
            Map<String, ?> stored = prefs(context, file).getAll();
            JSONObject values = new JSONObject();
            for (String key : keys(file, stored.keySet())) {
                Object value = stored.get(key);
                if (value instanceof Boolean || value instanceof Integer || value instanceof String) values.put(key, value);
                else if (value instanceof Long) values.put(key, new JSONObject().put("long", value));
                else if (value instanceof Float) values.put(key, new JSONObject().put("float", ((Float) value).doubleValue()));
            }
            files.put(file, values);
        }
        TreeSet<String> unlisted = new TreeSet<>(prefs(context, MAIN).getAll().keySet());
        unlisted.removeAll(keys(MAIN, unlisted));
        files.put("unlisted", new JSONArray(unlisted));
        files.put("languages", prefs(context, MAIN).getString("list_enabled_locales", ""));
        return files;
    }
}
