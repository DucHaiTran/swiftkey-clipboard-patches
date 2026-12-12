package app.morphe.extension.swiftkey;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.text.InputType;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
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

    /** The pause after a spoken mark, from 0.25 to 2 seconds in steps of 0.25. */
    private void addDelay(LinearLayout body, SharedPreferences prefs) {
        TextView label = text("", 15, false, false);
        SeekBar bar = new SeekBar(this);
        int step = VoiceTypingHooks.DELAY_STEP;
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
        label.setText(tr("Pause before the mark: ", "Ngừng bao lâu thì ra dấu: ") + seconds(delay, Texts.vietnamese(this))
            + tr(" seconds", " giây"));
    }

    /** 500 gives "0.5", or "0,5" in Vietnamese; no trailing zeros. */
    static String seconds(int millis, boolean vietnamese) {
        String value = BigDecimal.valueOf(millis).movePointLeft(3).stripTrailingZeros().toPlainString();
        return vietnamese ? value.replace('.', ',') : value;
    }

    // ---- Spoken phrases ----

    private static final String NEWLINE_SYMBOL = "↵";
    private static final String SPACE_SYMBOL = "␣";
    private static final String[] QUICK_MARKS = {".", ",", "?", "!", ":", ";", "…", "(", ")", "\"", "-", "/",
        NEWLINE_SYMBOL, SPACE_SYMBOL, VoicePunctuationRules.DELETE_WORD_MARK};
    private LinearLayout ruleList;

    private void addRules(LinearLayout body) {
        body.addView(text(tr("Spoken phrases", "Cụm từ đọc dấu"), 16, true, false));
        body.addView(text(tr("Each phrase becomes its mark when you pause after it. \"Xóa từ\" removes the word before it.",
            "Mỗi cụm từ thành dấu khi bạn ngừng sau nó. \"Xóa từ\" xóa từ đứng trước."), 14, false, true));
        body.addView(row(tr("Add a phrase", "Thêm cụm từ"), tr("Your own phrase and the mark it types",
            "Cụm từ của bạn và dấu nó gõ ra"), view -> showEditor(-1)));
        body.addView(row(tr("Restore the defaults", "Khôi phục mặc định"), tr("Brings back the built-in list",
            "Đưa danh sách về như ban đầu"), view -> new AlertDialog.Builder(this)
                .setTitle(tr("Restore the defaults", "Khôi phục mặc định"))
                .setMessage(tr("Your own phrases and changes will be removed.", "Các cụm từ tự thêm và thay đổi sẽ bị xóa."))
                .setPositiveButton(tr("Restore", "Khôi phục"), (dialog, which) -> {
                    VoiceTypingHooks.writeRules(this, null);
                    showRules();
                })
                .setNegativeButton(tr("Cancel", "Hủy"), null)
                .show()));
        ruleList = new LinearLayout(this);
        ruleList.setOrientation(LinearLayout.VERTICAL);
        body.addView(ruleList);
        showRules();
    }

    private LinearLayout row(String title, String summary, android.view.View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));
        TextView first = text(title, 16, false, false);
        first.setPadding(0, dp(2), 0, 0);
        TextView second = text(summary, 13, false, true);
        second.setPadding(0, 0, 0, dp(2));
        row.addView(first);
        row.addView(second);
        android.util.TypedValue ripple = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        row.setBackgroundResource(ripple.resourceId);
        row.setClickable(true);
        row.setOnClickListener(click);
        return row;
    }

    private void showRules() {
        ruleList.removeAllViews();
        List<VoicePunctuationRules.Rule> rules = VoiceTypingHooks.readRules(this);
        ruleList.addView(text(tr("Phrases", "Danh sách") + " (" + rules.size() + ")", 14, true, true));
        for (int index = 0; index < rules.size(); index++) {
            VoicePunctuationRules.Rule rule = rules.get(index);
            int position = index;
            String state = rule.enabled ? tr("On", "Bật") : tr("Off", "Tắt");
            String origin = rule.builtIn ? tr("Built in", "Có sẵn") : tr("Your own", "Tự thêm");
            ruleList.addView(row("“" + rule.phrase + "”  →  " + markLabel(rule.mark), state + " · " + origin,
                view -> showEditor(position)));
        }
    }

    private String markLabel(String mark) {
        if ("\n".equals(mark)) return NEWLINE_SYMBOL + " " + tr("New line", "Xuống dòng");
        if (" ".equals(mark)) return SPACE_SYMBOL + " " + tr("Space", "Dấu cách");
        if (VoicePunctuationRules.DELETE_WORD_MARK.equals(mark)) return mark + " " + tr("Delete the word before", "Xóa từ trước");
        return mark;
    }

    private static String markToField(String mark) {
        if ("\n".equals(mark)) return NEWLINE_SYMBOL;
        if (" ".equals(mark)) return SPACE_SYMBOL;
        return mark;
    }

    private static String fieldToMark(String field) {
        if (field == null) return "";
        if (field.contains(NEWLINE_SYMBOL)) return "\n";
        if (field.equals(SPACE_SYMBOL) || (!field.isEmpty() && field.trim().isEmpty())) return " ";
        return field.trim();
    }

    private void showEditor(int position) {
        List<VoicePunctuationRules.Rule> rules = new ArrayList<>(VoiceTypingHooks.readRules(this));
        VoicePunctuationRules.Rule existing = position >= 0 && position < rules.size() ? rules.get(position) : null;
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), dp(12), dp(20), dp(4));
        container.addView(text(tr("Spoken phrase", "Cụm từ khi nói"), 13, false, true));
        EditText phraseInput = new EditText(this);
        phraseInput.setSingleLine(true);
        phraseInput.setInputType(InputType.TYPE_CLASS_TEXT);
        phraseInput.setHint(tr("for example: chấm hỏi", "ví dụ: chấm hỏi"));
        if (existing != null) {
            phraseInput.setText(existing.phrase);
            phraseInput.setSelection(existing.phrase.length());
        }
        container.addView(phraseInput);
        container.addView(text(tr("Mark", "Dấu"), 13, false, true));
        EditText markInput = new EditText(this);
        markInput.setSingleLine(true);
        markInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        markInput.setHint(tr("1 to 8 characters", "1 đến 8 ký tự"));
        if (existing != null) markInput.setText(markToField(existing.mark));
        container.addView(markInput);
        HorizontalScrollView quickScroll = new HorizontalScrollView(this);
        quickScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout quickRow = new LinearLayout(this);
        for (String quick : QUICK_MARKS) {
            Button chip = new Button(this, null, android.R.attr.buttonStyleSmall);
            chip.setText(quick);
            chip.setAllCaps(false);
            chip.setMinWidth(dp(40));
            chip.setMinimumWidth(dp(40));
            chip.setOnClickListener(view -> {
                markInput.setText(quick);
                markInput.setSelection(quick.length());
            });
            quickRow.addView(chip, new LinearLayout.LayoutParams(-2, -2));
        }
        quickScroll.addView(quickRow);
        container.addView(quickScroll);
        CheckBox enabledBox = new CheckBox(this);
        enabledBox.setText(tr("On", "Bật"));
        enabledBox.setChecked(existing == null || existing.enabled);
        // Tinted like the text, so the box shows on a dark dialog too.
        int color = phraseInput.getCurrentTextColor();
        enabledBox.setTextColor(color);
        enabledBox.setButtonTintList(ColorStateList.valueOf(color));
        container.addView(enabledBox);
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
            .setTitle(existing == null ? tr("Add a phrase", "Thêm cụm từ") : tr("Edit the phrase", "Sửa cụm từ"))
            .setView(container)
            .setPositiveButton(tr("Save", "Lưu"), (dialog, which) -> {
                String phrase = phraseInput.getText() == null ? "" : phraseInput.getText().toString();
                String mark = fieldToMark(markInput.getText() == null ? "" : markInput.getText().toString());
                if (!VoicePunctuationRules.isValidPhrase(phrase) || !VoicePunctuationRules.isValidMark(mark)) {
                    android.widget.Toast.makeText(this, tr("The phrase needs 1 to 40 characters and the mark 1 to 8.",
                        "Cụm từ cần 1–40 ký tự và dấu cần 1–8 ký tự."), android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                VoicePunctuationRules.Rule updated = new VoicePunctuationRules.Rule(phrase, mark, enabledBox.isChecked(),
                    existing != null && existing.builtIn && VoicePunctuationRules.normalize(phrase).equals(existing.key));
                if (existing != null) rules.set(position, updated); else rules.add(0, updated);
                VoiceTypingHooks.writeRules(this, rules);
                showRules();
            })
            .setNegativeButton(tr("Cancel", "Hủy"), null);
        if (existing != null) {
            builder.setNeutralButton(tr("Delete", "Xóa"), (dialog, which) -> {
                rules.remove(position);
                VoiceTypingHooks.writeRules(this, rules.isEmpty() ? null : rules);
                showRules();
            });
        }
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        dialog.show();
        phraseInput.requestFocus();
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
        body.addView(text(tr("Say \"chấm\", \"phẩy\", \"chấm hỏi\", \"xuống dòng\"… and pause to type the mark. If you go on "
            + "speaking at once, the word stays a word. \"3 phẩy 5\" and \"google chấm com\" are joined without a pause. "
            + "Say \"xóa từ\" and pause to remove the word before it.",
            "Nói \"chấm\", \"phẩy\", \"chấm hỏi\", \"xuống dòng\"… rồi ngừng một chút để gõ dấu. Nếu nói tiếp ngay thì chữ "
            + "được giữ nguyên. \"3 phẩy 5\", \"google chấm com\" được viết liền, không cần ngừng. Nói \"xóa từ\" rồi ngừng "
            + "để xóa từ đứng trước."), 14, false, true));
        addDelay(body, prefs);
        body.addView(toggle(tr("Capitalize sentences", "Tự viết hoa đầu câu"), VoiceTypingHooks.KEY_AUTO_CAPITALIZE, true, prefs));
        body.addView(text(tr("Capital letter after \". ? ! …\" and at the start of a line.",
            "Viết hoa chữ đầu sau \". ? ! …\" và ở đầu dòng."), 14, false, true));
        addRules(body);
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
