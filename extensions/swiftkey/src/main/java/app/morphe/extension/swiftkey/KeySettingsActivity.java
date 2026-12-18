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
            KeyHints.rebuild(this);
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

        Switch noTones = new Switch(this);
        noTones.setText(tr("No tone marks on long-press", "Tắt dấu thanh khi nhấn giữ"));
        noTones.setTextSize(17);
        noTones.setTextColor(text);
        noTones.setMinHeight(dp(56));
        noTones.setChecked(prefs.getBoolean(KeyHints.KEY_NO_TONES, false));
        symbolsFirst.setEnabled(!noTones.isChecked());
        noTones.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean(KeyHints.KEY_NO_TONES, checked).commit();
            symbolsFirst.setEnabled(!checked);
            KeyHints.rebuild(this);
        });
        body.addView(noTones);

        TextView noTonesAbout = new TextView(this);
        noTonesAbout.setText(tr("Languages such as Vietnamese: the long-press characters and the small characters "
                + "on the keys are the same as the English layout, without tone marks.",
            "Các ngôn ngữ như Tiếng Việt: ký tự nhấn giữ và ký tự nhỏ trên phím giống hệt bố cục Tiếng Anh, "
                + "không có dấu thanh."));
        noTonesAbout.setTextSize(14);
        noTonesAbout.setTextColor(muted);
        noTonesAbout.setPadding(0, dp(4), 0, dp(16));
        body.addView(noTonesAbout);

        TextView extra = new TextView(this);
        extra.setText(tr("Letter keys of the English and Vietnamese layouts get a second long-press character, "
                + "including { } [ ] \\ | ` ~ (C, V, B and N keep one). The small characters on the keys follow "
                + "SwiftKey's Layout & keys > Long-press symbols. The currency key follows the keyboard's language.",
            "Phím chữ của bố cục Tiếng Anh và Tiếng Việt có thêm ký tự nhấn giữ thứ 2, gồm cả { } [ ] \\ | ` ~ "
                + "(C, V, B, N giữ 1 ký tự). Ký tự nhỏ trên phím hiện hay ẩn theo Bố cục & phím > Ký hiệu nhấn và giữ. "
                + "Phím tiền tệ theo ngôn ngữ bàn phím."));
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
