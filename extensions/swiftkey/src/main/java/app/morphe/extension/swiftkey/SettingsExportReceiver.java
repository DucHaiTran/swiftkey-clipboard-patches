package app.morphe.extension.swiftkey;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import org.json.JSONException;

/**
 * Answers "adb shell am broadcast" with this device's keyboard settings, so a build can use them as
 * defaults. The manifest requires android.permission.DUMP, which adb has and other apps cannot get.
 */
public final class SettingsExportReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        try {
            String json = DefaultSettings.export(context.getApplicationContext()).toString();
            setResultData(Base64.encodeToString(json.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
            setResultCode(1);
        } catch (JSONException | RuntimeException error) {
            setResultData(String.valueOf(error));
            setResultCode(2);
        }
    }
}
