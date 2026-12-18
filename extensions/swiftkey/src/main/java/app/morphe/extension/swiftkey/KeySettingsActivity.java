package app.morphe.extension.swiftkey;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** Private activity, reached from SwiftKey settings, for the long-press keys option. */
public final class KeySettingsActivity extends Activity {
    /** SwiftKey keeps the keys it built; the keyboard runs in this process, so it restarts to rebuild them. */
    private boolean changed;

    @Override protected void onStop() {
        super.onStop();
        if (!changed) return;
        changed = false;
        android.util.Log.i("MorpheKeys", "restarting SwiftKey to rebuild the keys");
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    @Override public void onCreate(Bundle state) {
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
        setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);
        int text = dark ? Color.rgb(237, 242, 245) : Color.rgb(26, 37, 44);
        int muted = dark ? Color.rgb(167, 182, 191) : Color.rgb(88, 106, 116);
        SharedPreferences prefs = getSharedPreferences(KeyHints.PREFS, Context.MODE_PRIVATE);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(24), dp(20), dp(24));

        TextView title = new TextView(this);
        title.setText(tr("Long-press keys", "Phím nhấn giữ"));
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextColor(text);
        title.setPadding(0, dp(8), 0, dp(16));
        body.addView(title);

        Switch symbolsFirst = new Switch(this);
        symbolsFirst.setText(tr("Symbols before tone marks", "Ưu tiên ký hiệu trước dấu thanh"));
        symbolsFirst.setTextSize(17);
        symbolsFirst.setTextColor(text);
        symbolsFirst.setMinHeight(dp(56));
        symbolsFirst.setChecked(prefs.getBoolean(KeyHints.KEY_SYMBOLS_FIRST, false));
        symbolsFirst.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean(KeyHints.KEY_SYMBOLS_FIRST, checked).commit();
            changed = !changed;
        });
        body.addView(symbolsFirst);

        TextView about = new TextView(this);
        about.setText(tr("Vietnamese: holding G gives - first and the grave accent second; H, J, K and L the same. "
                + "The small characters on the keys change order too.",
            "Tiếng Việt: nhấn giữ G thì \"-\" là lựa chọn đầu, dấu huyền là lựa chọn thứ 2; H, J, K, L cũng vậy. "
                + "Ký tự nhỏ trên phím cũng đổi thứ tự."));
        about.setTextSize(14);
        about.setTextColor(muted);
        about.setPadding(0, dp(4), 0, dp(16));
        body.addView(about);

        TextView extra = new TextView(this);
        extra.setText(tr("Every letter key of the English and Vietnamese layouts holds two characters, "
                + "including { } [ ] \\ | ` ~, and shows both. The currency key follows the keyboard's language.",
            "Mỗi phím chữ của bố cục Tiếng Anh và Tiếng Việt có hai ký tự nhấn giữ, gồm cả { } [ ] \\ | ` ~, "
                + "và hiện cả hai trên phím. Phím tiền tệ theo ngôn ngữ bàn phím."));
        extra.setTextSize(14);
        extra.setTextColor(muted);
        body.addView(extra);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        setContentView(scroll);
    }

    private String tr(String english, String vietnamese) {
        return Texts.tr(this, english, vietnamese);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
