package app.morphe.extension.swiftkey;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import java.util.Locale;

/** Private activity, reached from SwiftKey settings, for the Gboard-style voice typing options. */
public final class VoiceTypingSettingsActivity extends Activity {
    private boolean dark;
    private int textColor;
    private int mutedColor;

    @Override public void onCreate(Bundle state) {
        dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
        setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);
        textColor = dark ? Color.rgb(237, 242, 245) : Color.rgb(26, 37, 44);
        mutedColor = dark ? Color.rgb(167, 182, 191) : Color.rgb(88, 106, 116);
        buildScreen();
    }

    private String tr(String english, String vietnamese) {
        return Texts.tr(this, english, vietnamese);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView text(String label, int size, boolean strong, boolean muted) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(size);
        view.setTextColor(muted ? mutedColor : textColor);
        if (strong) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setPadding(0, dp(8), 0, dp(8));
        return view;
    }

    private Switch toggle(String label, String key, boolean fallback, SharedPreferences prefs) {
        Switch view = new Switch(this);
        view.setText(label);
        view.setTextSize(17);
        view.setTextColor(textColor);
        view.setMinHeight(dp(56));
        view.setChecked(prefs.getBoolean(key, fallback));
        view.setOnCheckedChangeListener((CompoundButton button, boolean checked) ->
            prefs.edit().putBoolean(key, checked).apply());
        return view;
    }

    /** The pause after "chấm" or "phẩy", from 0.5 to 3 seconds in steps of 0.1. */
    private void addDelay(LinearLayout body, SharedPreferences prefs) {
        TextView label = text("", 15, false, false);
        SeekBar bar = new SeekBar(this);
        int step = 100;
        bar.setMax((VoiceTypingHooks.MAX_DELAY - VoiceTypingHooks.MIN_DELAY) / step);
        bar.setProgress((VoiceTypingHooks.punctuationDelay(this) - VoiceTypingHooks.MIN_DELAY) / step);
        bar.setMinimumHeight(dp(48));
        bar.setContentDescription(tr("Pause before the mark", "Thời gian ngừng trước khi ra dấu"));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar view, int progress, boolean fromUser) {
                int delay = VoiceTypingHooks.MIN_DELAY + progress * step;
                showDelay(label, delay);
                if (fromUser) prefs.edit().putInt(VoiceTypingHooks.KEY_PUNCTUATION_DELAY, delay).apply();
            }

            @Override public void onStartTrackingTouch(SeekBar view) {}
            @Override public void onStopTrackingTouch(SeekBar view) {}
        });
        showDelay(label, VoiceTypingHooks.punctuationDelay(this));
        body.addView(label);
        body.addView(bar);
    }

    private void showDelay(TextView label, int delay) {
        label.setText(String.format(Texts.vietnamese(this) ? new Locale("vi") : Locale.ENGLISH,
            tr("Pause before the mark: %.1f seconds", "Ngừng bao lâu thì ra dấu: %.1f giây"), delay / 1000f));
    }

    private void buildScreen() {
        SharedPreferences prefs = VoiceTypingHooks.prefs(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(dark ? Color.rgb(16, 24, 31) : Color.WHITE);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(dp(20) + insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                dp(20) + insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        Button back = new Button(this);
        back.setText("‹");
        back.setContentDescription(tr("Back", "Quay lại"));
        back.setOnClickListener(view -> finish());
        header.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        header.addView(text(tr("Voice and translation", "Giọng nói và dịch"), 21, true, false), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(header);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.addView(toggle(tr("Stop after sending", "Tự dừng sau khi gửi tin"), VoiceTypingHooks.KEY_STOP_AFTER_SEND, true, prefs));
        body.addView(text(tr("When WhatsApp, Telegram and similar apps empty the text field after you tap Send, the keyboard "
            + "stops listening and does not type the sent message again.",
            "Khi WhatsApp, Telegram… xóa ô soạn thảo sau lúc bạn bấm Gửi, bàn phím dừng nghe "
            + "và không chèn lại đoạn tin đã gửi."), 14, false, true));
        body.addView(toggle(tr("Say punctuation", "Đọc dấu câu"), VoiceTypingHooks.KEY_SPOKEN_PUNCTUATION, true, prefs));
        body.addView(text(tr("Say \"chấm\" or \"phẩy\" and pause to type \".\" or \",\"; also \"chấm hỏi\", \"chấm than\" and "
            + "\"chấm phẩy\". If you go on speaking, the word stays a word. \"Dấu chấm\", \"dấu phẩy\" and \"dấu hai chấm\" "
            + "type the mark without a pause.",
            "Nói \"chấm\" hoặc \"phẩy\" rồi ngừng một chút để gõ \".\" hoặc \",\"; có thể nói cả \"chấm hỏi\", \"chấm than\", "
            + "\"chấm phẩy\". Nếu bạn nói tiếp ngay thì chữ được giữ nguyên. Nói \"dấu chấm\", \"dấu phẩy\", \"dấu hai chấm\" "
            + "thì ra dấu luôn, không cần ngừng."), 14, false, true));
        addDelay(body, prefs);
        body.addView(toggle(tr("Toolbar while speaking or translating", "Thanh công cụ khi nói và dịch"), VoiceTypingHooks.KEY_TOOLBAR, true, prefs));
        body.addView(text(tr("Keeps the toolbar above the voice bar and the translator. The arrow at the left of the suggestions hides and "
            + "shows it.",
            "Giữ thanh công cụ ở phía trên thanh nhập giọng nói và ô dịch. Mũi tên ở đầu bên trái hàng gợi ý dùng để ẩn "
            + "hoặc hiện thanh công cụ."), 14, false, true));
        body.addView(text(tr("Translate by voice", "Dịch bằng giọng nói"), 16, true, false));
        body.addView(text(tr("Open SwiftKey's Translator and tap the microphone at the end of its \"Type to translate\" "
            + "box. What you say appears in the box in the source language, and SwiftKey types the translation, "
            + "as with Gboard. Tap the microphone again to stop.",
            "Mở Dịch thuật của SwiftKey rồi bấm nút micro ở cuối ô \"Nhập vào đây để dịch\". Lời bạn nói hiện "
            + "trong ô theo ngôn ngữ nguồn và SwiftKey gõ bản dịch vào ứng dụng, giống Gboard. Bấm micro lần nữa "
            + "để dừng."), 14, false, true));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        root.requestApplyInsets();
    }
}
