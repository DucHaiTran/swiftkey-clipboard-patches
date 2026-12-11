package app.morphe.extension.swiftkey;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

@RunWith(RobolectricTestRunner.class)
public class DefaultSettingsTest {
    private Context context;
    private SharedPreferences main;
    private SharedPreferences toolbar;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        main = context.getSharedPreferences(context.getPackageName() + "_preferences", Context.MODE_PRIVATE);
        toolbar = ToolbarHooks.prefs(context);
    }

    private static String encoded(JSONObject settings) {
        return Base64.encodeToString(settings.toString().getBytes(), Base64.NO_WRAP);
    }

    private void clear() {
        for (String name : new String[]{context.getPackageName() + "_preferences", ToolbarHooks.PREFS,
            VoiceTypingHooks.PREFS, "morphe_default_settings"})
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test public void exportedSettingsComeBackOnANewDevice() throws Exception {
        main.edit().putBoolean("pref_arrows_key", true).putInt("long_press_timeout", 250)
            .putString("pref_number_display_key", "top_row").putString("vi_VN_layout", "qwerty")
            .putString("cloud_account_identifier", "me").commit();
        toolbar.edit().putBoolean("enabled", true).putString("order", "4,2").putString("catalog", "[]").commit();
        JSONObject exported = DefaultSettings.export(context);
        assertFalse(exported.getJSONObject("main").has("cloud_account_identifier"));
        assertFalse(exported.getJSONObject(ToolbarHooks.PREFS).has("catalog"));

        clear();
        assertEquals(6, DefaultSettings.apply(context, encoded(exported)));
        assertTrue(main.getBoolean("pref_arrows_key", false));
        assertEquals(250, main.getInt("long_press_timeout", 0));
        assertEquals("top_row", main.getString("pref_number_display_key", ""));
        assertEquals("qwerty", main.getString("vi_VN_layout", ""));
        assertEquals("4,2", toolbar.getString("order", ""));
        assertFalse(main.contains("cloud_account_identifier"));
    }

    @Test public void existingChoicesAreKeptAndDefaultsRunOnce() throws Exception {
        String defaults = encoded(new JSONObject()
            .put("main", new JSONObject().put("pref_arrows_key", true).put("pref_auto_caps", true))
            .put(ToolbarHooks.PREFS, new JSONObject().put("enabled", true).put("order", "4,2")));
        main.edit().putBoolean("pref_arrows_key", false).commit();
        // Stored by the toolbar hook itself, not by the user.
        toolbar.edit().putString("order", "0,1,2,3").commit();
        DefaultSettings.apply(context, defaults);
        assertFalse(main.getBoolean("pref_arrows_key", true));
        assertTrue(main.getBoolean("pref_auto_caps", false));
        assertEquals("4,2", toolbar.getString("order", ""));

        main.edit().remove("pref_auto_caps").commit();
        toolbar.edit().putString("order", "7").commit();
        assertEquals(0, DefaultSettings.apply(context, defaults));
        assertFalse(main.contains("pref_auto_caps"));
        assertEquals("7", toolbar.getString("order", ""));
    }
}
