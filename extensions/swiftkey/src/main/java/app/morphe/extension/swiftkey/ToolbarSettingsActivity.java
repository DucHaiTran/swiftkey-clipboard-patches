package app.morphe.extension.swiftkey;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Private activity reached through a native SwiftKey settings preference. */
public final class ToolbarSettingsActivity extends Activity {
    private final LinkedHashMap<Integer, Item> catalog = new LinkedHashMap<>();
    private List<Integer> selected;
    private boolean enabled;
    private boolean scroll;
    private int visible;
    private int pinned;
    private int pinnedRight;
    private boolean dark;
    private int textColor;
    private int mutedColor;
    private int cardColor;
    private LinearLayout rows;
    private TextView count;
    private EditText preview;
    private Switch toggle;
    private SharedPreferences preferences;

    static final class Item {
        final int id;
        final String label;
        final int icon;
        Item(int id, String label, int icon) { this.id = id; this.label = label; this.icon = icon; }
    }

    /** English, or Vietnamese when the app or system language is Vietnamese. */
    private String tr(String english, String vietnamese) {
        return Texts.vietnamese(this) ? vietnamese : english;
    }

    @Override public void onCreate(Bundle state) {
        dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
        setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);
        // The preview field and the buttons stay above the keyboard.
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        preferences = ToolbarHooks.prefs(this);
        selected = ToolbarSelection.parse(state == null ? preferences.getString("order", "2,4,0")
            : state.getString("order", "2,4,0"));
        if (selected.isEmpty()) selected.add(0);
        enabled = state == null ? preferences.getBoolean("enabled", false) : state.getBoolean("enabled");
        scroll = state == null ? ToolbarHooks.scrolls(preferences) : state.getBoolean("scroll");
        visible = state == null ? preferences.getInt(ToolbarHooks.KEY_VISIBLE, 0) : state.getInt("visible");
        pinned = state == null ? preferences.getInt(ToolbarHooks.KEY_PINNED, -1) : state.getInt("pinned");
        pinnedRight = state == null ? preferences.getInt(ToolbarHooks.KEY_PINNED_RIGHT, ToolbarSelection.MORE)
            : state.getInt("pinnedRight");
        loadCatalog();
        textColor = dark ? Color.rgb(237, 242, 245) : Color.rgb(26, 37, 44);
        mutedColor = dark ? Color.rgb(167, 182, 191) : Color.rgb(88, 106, 116);
        cardColor = dark ? Color.rgb(29, 39, 47) : Color.rgb(238, 244, 246);
        buildScreen();
    }

    @Override public void onSaveInstanceState(Bundle state) {
        state.putString("order", ToolbarSelection.encode(selected));
        state.putBoolean("enabled", enabled);
        state.putBoolean("scroll", scroll);
        state.putInt("visible", visible);
        state.putInt("pinned", pinned);
        state.putInt("pinnedRight", pinnedRight);
        super.onSaveInstanceState(state);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }
    private TextView text(String label, int size, boolean strong) {
        TextView view = new TextView(this);
        view.setText(label); view.setTextSize(size); view.setTextColor(textColor);
        if (strong) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setPadding(0, dp(8), 0, dp(8));
        return view;
    }
    private Button button(String label, View.OnClickListener click) {
        Button button = new Button(this); button.setText(label); button.setAllCaps(false);
        button.setMinHeight(dp(48)); button.setOnClickListener(click);
        return button;
    }

    private void buildScreen() {
        LinearLayout root = column();
        root.setBackgroundColor(dark ? Color.rgb(16, 24, 31) : Color.WHITE);
        root.setPadding(dp(20), 0, dp(20), 0);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(dp(20) + insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                dp(20) + insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        Button back = button("‹", view -> finish()); back.setContentDescription(tr("Back", "Quay lại"));
        header.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        header.addView(text(tr("Toolbar shortcuts", "Lối tắt thanh công cụ"), 21, true), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(header);

        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true);
        LinearLayout body = column();
        TextView intro = text(tr("Select only the items you want to show. You can keep fewer than six shortcuts.", "Chỉ chọn những mục bạn muốn hiện. Có thể để ít hơn sáu lối tắt."), 15, false);
        intro.setTextColor(mutedColor); body.addView(intro);
        toggle = new Switch(this); toggle.setText(tr("Use my toolbar", "Dùng thanh công cụ của tôi")); toggle.setTextSize(17);
        toggle.setTextColor(textColor); toggle.setMinHeight(dp(56)); toggle.setChecked(enabled);
        toggle.setOnCheckedChangeListener((button, checked) -> enabled = checked);
        body.addView(toggle);
        count = text("", 14, true); body.addView(count);
        TextView help = text(tr("Hold and drag a shortcut, or use the arrows, to reorder. Hidden items, and items without room, stay in More options.", "Giữ và kéo một lối tắt, hoặc dùng mũi tên, để sắp xếp. Mục bị ẩn hoặc không đủ chỗ vẫn nằm trong Tùy chọn khác."), 14, false);
        help.setTextColor(mutedColor); body.addView(help);
        rows = column(); body.addView(rows);
        body.addView(scrollRows());
        body.addView(switchTargetRow());
        TextView fixed = text(tr("More options stays available. Keep at least one shortcut selected.", "Tùy chọn khác luôn có sẵn. Giữ ít nhất một lối tắt được chọn."), 13, false);
        fixed.setTextColor(mutedColor); body.addView(fixed);
        scroll.addView(body); root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout footer = column();
        preview = new EditText(this);
        preview.setHint(tr("Type here to try the keyboard", "Gõ thử ở đây để xem bàn phím"));
        preview.setTextColor(textColor); preview.setHintTextColor(mutedColor);
        preview.setVisibility(View.GONE);
        footer.addView(preview, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout actions = new LinearLayout(this);
        actions.addView(button(tr("Save changes", "Lưu thay đổi"), view -> save()), new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(button(tr("Preview keyboard", "Xem trước bàn phím"), view -> preview()), new LinearLayout.LayoutParams(0, -2, 1));
        footer.addView(actions);
        footer.addView(button(tr("Restore SwiftKey default", "Khôi phục mặc định của SwiftKey"), view -> new AlertDialog.Builder(this)
            .setTitle(tr("Restore toolbar?", "Khôi phục thanh công cụ?"))
            .setMessage(tr("SwiftKey takes back control of the toolbar shortcuts and their order.", "SwiftKey sẽ tự quản lý lại các lối tắt và thứ tự của thanh công cụ."))
            .setNegativeButton(tr("Cancel", "Hủy"), null)
            .setPositiveButton(tr("Restore", "Khôi phục"), (dialog, which) -> {
                preferences.edit().remove("order").putBoolean("enabled", false).apply();
                ToolbarHooks.refresh(); finish();
            }).show()));
        root.addView(footer); setContentView(root); root.requestApplyInsets();
        renderRows();
    }

    private void renderRows() {
        rows.removeAllViews();
        count.setText(selected.size() + (selected.size() == 1 ? tr(" shortcut + More options", " lối tắt + Tùy chọn khác") : tr(" shortcuts + More options", " lối tắt + Tùy chọn khác")));
        rows.addView(text(tr("On your toolbar", "Trên thanh công cụ"), 16, true));
        for (int i = 0; i < selected.size(); i++) {
            Item item = catalog.get(selected.get(i));
            if (item != null) rows.addView(itemRow(item, i));
        }
        rows.addView(text(tr("Other shortcuts", "Lối tắt khác"), 16, true));
        for (Item item : catalog.values()) if (!selected.contains(item.id)) rows.addView(itemRow(item, -1));
    }

    private LinearLayout itemRow(Item item, int position) {
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(cardColor);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.bottomMargin = dp(6); row.setLayoutParams(rowParams);
        CheckBox check = new CheckBox(this); check.setChecked(position >= 0);
        check.setContentDescription((position >= 0 ? tr("Hide ", "Ẩn ") : tr("Show ", "Hiện ")) + item.label);
        row.addView(check, new LinearLayout.LayoutParams(dp(48), dp(56)));
        ImageView icon = new ImageView(this);
        try { if (item.icon != 0) icon.setImageResource(item.icon); }
        catch (android.content.res.Resources.NotFoundException ignored) { /* Old descriptor after an app update. */ }
        icon.setColorFilter(textColor); icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView label = text(item.label, 15, false); label.setPadding(dp(10), dp(8), dp(4), dp(8));
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        label.setOnClickListener(view -> check.performClick());
        if (position >= 0) {
            dragOnHold(row, row);
            dragOnHold(label, row);
            dragOnHold(icon, row);
            row.setClickable(true);
        }
        check.setOnCheckedChangeListener((button, checked) -> {
            if (checked) { if (!selected.contains(item.id)) selected.add(item.id); }
            else {
                if (selected.size() == 1) {
                    check.setChecked(true);
                    Toast.makeText(this, tr("Keep at least one shortcut.", "Giữ ít nhất một lối tắt."), Toast.LENGTH_SHORT).show();
                    return;
                }
                selected.remove(Integer.valueOf(item.id));
            }
            toggle.setChecked(true); renderRows();
        });
        if (position >= 0) {
            Button up = button("↑", view -> move(position, -1));
            up.setContentDescription(tr("Move " + item.label + " up", "Chuyển " + item.label + " lên")); up.setEnabled(position > 0);
            Button down = button("↓", view -> move(position, 1));
            down.setContentDescription(tr("Move " + item.label + " down", "Chuyển " + item.label + " xuống")); down.setEnabled(position < selected.size() - 1);
            row.addView(up, new LinearLayout.LayoutParams(dp(48), dp(48)));
            row.addView(down, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        return row;
    }

    /** Scrolling toolbar: on or off, how many items fit at once, and the item pinned to the left edge. */
    private LinearLayout scrollRows() {
        LinearLayout section = column();
        section.setPadding(0, dp(12), 0, 0);
        section.addView(text(tr("Scrolling", "Cuộn ngang"), 16, true));
        Switch scrolling = new Switch(this);
        scrolling.setText(tr("Scroll the toolbar sideways", "Cuộn ngang thanh công cụ"));
        scrolling.setTextSize(15); scrolling.setTextColor(textColor); scrolling.setMinHeight(dp(48));
        scrolling.setChecked(scroll);
        TextView help = text(tr("Every selected shortcut stays on the toolbar; swipe it sideways to see the rest. By default More options stays at the right edge; any shortcut can be pinned to either edge.",
            "Mọi lối tắt đã chọn đều nằm trên thanh công cụ, vuốt ngang để xem phần còn lại. Mặc định Tùy chọn khác ở mép phải; có thể cố định bất kỳ phím nào ở mép trái hoặc mép phải."), 13, false);
        help.setTextColor(mutedColor);
        TextView fit = choiceRow();
        TextView left = choiceRow();
        TextView right = choiceRow();
        Runnable show = () -> {
            fit.setText(tr("Shortcuts visible at once: ", "Số phím hiện cùng lúc: ")
                + (visible > 0 ? String.valueOf(visible) : tr("automatic", "tự động")) + "  ›");
            left.setText(tr("Pinned to the left edge: ", "Cố định ở mép trái: ") + pinLabel(pinned) + "  ›");
            right.setText(tr("Pinned to the right edge: ", "Cố định ở mép phải: ") + pinLabel(pinnedRight) + "  ›");
            for (TextView row : new TextView[]{fit, left, right}) {
                row.setEnabled(scroll);
                row.setAlpha(scroll ? 1f : 0.5f);
            }
        };
        scrolling.setOnCheckedChangeListener((button, checked) -> {
            scroll = checked;
            if (checked) toggle.setChecked(true);
            show.run();
        });
        fit.setOnClickListener(view -> {
            String[] labels = new String[10];
            labels[0] = tr("Automatic", "Tự động");
            for (int i = 1; i < labels.length; i++) labels[i] = String.valueOf(i + 2);
            new AlertDialog.Builder(this).setTitle(tr("Shortcuts visible at once", "Số phím hiện cùng lúc"))
                .setSingleChoiceItems(labels, visible > 0 ? Math.max(0, Math.min(9, visible - 2)) : 0, (dialog, which) -> {
                    visible = which == 0 ? 0 : which + 2;
                    show.run(); dialog.dismiss();
                }).setNegativeButton(tr("Cancel", "Hủy"), null).show();
        });
        left.setOnClickListener(view -> pickPinned(tr("Pinned to the left edge", "Cố định ở mép trái"), pinned, id -> {
            pinned = id;
            if (id >= 0 && id == pinnedRight) pinnedRight = -1;
            show.run();
        }));
        right.setOnClickListener(view -> pickPinned(tr("Pinned to the right edge", "Cố định ở mép phải"), pinnedRight, id -> {
            pinnedRight = id;
            if (id >= 0 && id == pinned) pinned = -1;
            show.run();
        }));
        show.run();
        section.addView(scrolling);
        section.addView(help);
        section.addView(fit);
        section.addView(left);
        section.addView(right);
        return section;
    }

    private String pinLabel(int id) {
        if (id < 0) return tr("none", "không");
        if (id == ToolbarSelection.MORE) return tr("More options (…)", "Tùy chọn khác (…)");
        Item item = catalog.get(id);
        return item != null ? item.label : String.valueOf(id);
    }

    /** None, More options, or any shortcut; choosing one turns the custom toolbar on. */
    private void pickPinned(String title, int current, java.util.function.IntConsumer chosen) {
        List<Integer> ids = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        ids.add(-1); labels.add(tr("None", "Không"));
        ids.add(ToolbarSelection.MORE); labels.add(pinLabel(ToolbarSelection.MORE));
        for (Item item : catalog.values()) { ids.add(item.id); labels.add(item.label); }
        new AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(labels.toArray(new String[0]), Math.max(0, ids.indexOf(current)), (dialog, which) -> {
                chosen.accept(ids.get(which));
                if (ids.get(which) >= 0) toggle.setChecked(true);
                dialog.dismiss();
            }).setNegativeButton(tr("Cancel", "Hủy"), null).show();
    }

    private TextView choiceRow() {
        TextView row = text("", 15, false);
        row.setBackgroundColor(cardColor);
        row.setPadding(dp(12), dp(14), dp(12), dp(14));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(6);
        row.setLayoutParams(params);
        return row;
    }

    /** Which keyboard the Switch keyboard shortcut opens; saved at once. */
    private LinearLayout switchTargetRow() {
        LinearLayout row = column();
        row.setPadding(0, dp(12), 0, dp(8));
        row.addView(text(tr("Keyboard to switch to", "Bàn phím chuyển sang"), 16, true));
        TextView current = text("", 15, false);
        TextView summary = text(tr("The Switch keyboard shortcut opens this keyboard. If it is turned off in system settings, "
            + "GboardSamsung or the next keyboard that is on opens instead.",
            "Lối tắt Đổi bàn phím chuyển sang bàn phím này. Nếu nó đang tắt trong cài đặt hệ thống thì chuyển sang "
            + "GboardSamsung hoặc bàn phím đang bật kế tiếp."), 13, false);
        summary.setTextColor(mutedColor);
        Runnable show = () -> {
            List<String[]> enabled = KeyboardSwitch.choices(this);
            String wanted = KeyboardSwitch.readTarget(this);
            String used = KeyboardSwitch.resolveTarget(wanted, enabled);
            String label = used == null ? tr("No other keyboard is on", "Chưa bật bàn phím nào khác")
                : KeyboardSwitch.label(used, enabled);
            current.setText(label + "  ›");
        };
        show.run();
        current.setBackgroundColor(cardColor);
        current.setPadding(dp(12), dp(14), dp(12), dp(14));
        current.setOnClickListener(view -> {
            List<String[]> enabled = KeyboardSwitch.choices(this);
            if (enabled.isEmpty()) {
                Toast.makeText(this, tr("No other keyboard is on", "Chưa bật bàn phím nào khác"), Toast.LENGTH_SHORT).show();
                return;
            }
            String used = KeyboardSwitch.resolveTarget(KeyboardSwitch.readTarget(this), enabled);
            String[] labels = new String[enabled.size()];
            int checked = -1;
            for (int i = 0; i < enabled.size(); i++) {
                labels[i] = enabled.get(i)[1];
                if (enabled.get(i)[0].equals(used)) checked = i;
            }
            new AlertDialog.Builder(this)
                .setTitle(tr("Keyboard to switch to", "Bàn phím chuyển sang"))
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    KeyboardSwitch.writeTarget(this, enabled.get(which)[0]);
                    show.run();
                    dialog.dismiss();
                })
                .setNegativeButton(tr("Cancel", "Hủy"), null)
                .show();
        });
        row.addView(current);
        row.addView(summary);
        return row;
    }

    private void move(int position, int offset) {
        int target = position + offset;
        if (target < 0 || target >= selected.size()) return;
        Integer id = selected.remove(position); selected.add(target, id);
        toggle.setChecked(true); renderRows();
    }
    /** Saves the choices and opens the keyboard on a field here, so the toolbar shows them at once. */
    private void preview() {
        persist();
        ToolbarHooks.refresh();
        preview.setVisibility(View.VISIBLE);
        preview.requestFocus();
        preview.post(() -> {
            InputMethodManager manager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (manager != null) manager.showSoftInput(preview, InputMethodManager.SHOW_IMPLICIT);
        });
        Toast.makeText(this, tr("Saved; the keyboard shows the toolbar", "Đã lưu, bàn phím đang hiện thanh công cụ"), Toast.LENGTH_SHORT).show();
    }

    private void persist() {
        preferences.edit().putString("order", ToolbarSelection.encode(selected)).putBoolean("enabled", enabled)
            .putBoolean(ToolbarHooks.KEY_SCROLL, scroll).putInt(ToolbarHooks.KEY_VISIBLE, visible)
            .putInt(ToolbarHooks.KEY_PINNED, pinned).putInt(ToolbarHooks.KEY_PINNED_RIGHT, pinnedRight).commit();
    }

    /**
     * Hold a shortcut on the toolbar list, then drag it up or down. The neighbours move around the held
     * row, which never leaves its parent, so its touch stream is never cancelled.
     */
    private void dragOnHold(View handle, LinearLayout row) {
        final float[] start = new float[1];
        final boolean[] dragging = new boolean[1];
        final Runnable begin = () -> {
            dragging[0] = true;
            row.setElevation(dp(8));
            row.setAlpha(0.85f);
            row.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            if (row.getParent() != null) row.getParent().requestDisallowInterceptTouchEvent(true);
        };
        handle.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    start[0] = event.getRawY();
                    dragging[0] = false;
                    row.postDelayed(begin, ViewConfiguration.getLongPressTimeout());
                    return false;
                case MotionEvent.ACTION_MOVE: {
                    float dy = event.getRawY() - start[0];
                    if (!dragging[0]) {
                        if (Math.abs(dy) > ViewConfiguration.get(this).getScaledTouchSlop()) row.removeCallbacks(begin);
                        return false;
                    }
                    row.getParent().requestDisallowInterceptTouchEvent(true);
                    int index = rows.indexOfChild(row);
                    int position = index - 1;
                    if (dy > 0 && position + 1 < selected.size()) {
                        View below = rows.getChildAt(index + 1);
                        if (dy > below.getHeight() / 2f) {
                            rows.removeView(below);
                            rows.addView(below, index);
                            selected.add(position, selected.remove(position + 1));
                            start[0] += below.getHeight() + dp(6);
                            dy = event.getRawY() - start[0];
                        }
                    } else if (dy < 0 && position > 0) {
                        View above = rows.getChildAt(index - 1);
                        if (-dy > above.getHeight() / 2f) {
                            rows.removeView(above);
                            rows.addView(above, index);
                            selected.add(position, selected.remove(position - 1));
                            start[0] -= above.getHeight() + dp(6);
                            dy = event.getRawY() - start[0];
                        }
                    }
                    row.setTranslationY(dy);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    row.removeCallbacks(begin);
                    if (!dragging[0]) return false;
                    dragging[0] = false;
                    row.setTranslationY(0); row.setElevation(0); row.setAlpha(1f);
                    toggle.setChecked(true);
                    rows.post(this::renderRows);
                    return true;
                default:
                    return false;
            }
        });
    }

    private void save() {
        persist();
        ToolbarHooks.refresh(); Toast.makeText(this, tr("Toolbar saved", "Đã lưu thanh công cụ"), Toast.LENGTH_SHORT).show(); finish();
    }

    private void loadCatalog() {
        // Fallbacks make the editor usable before the keyboard is opened once.
        add(0, tr("Settings", "Cài đặt"), "ic_settings"); add(1, tr("Themes", "Giao diện"), "ic_themes");
        add(2, tr("Clipboard", "Bảng ghi tạm"), "ic_clipboard"); add(3, "Emoji", "ic_emoji_tab");
        add(4, "GIF", "ic_gif_unselected"); add(5, tr("Stickers", "Nhãn dán"), "ic_stickers");
        add(10, tr("Translator", "Dịch thuật"), "ic_translator"); add(14, tr("Languages and layouts", "Ngôn ngữ và bố cục"), "ic_layouts");
        add(15, tr("Resize", "Đổi kích thước"), "ic_resize"); add(17, tr("Tips", "Mẹo"), "ic_info_outline");
        add(20, tr("Modes", "Chế độ"), "ic_mode_switcher"); add(21, tr("Incognito", "Ẩn danh"), "ic_incognito_unselected");
        add(22, tr("Autocorrect", "Tự sửa lỗi"), "ic_autocorrect_unselected"); add(23, tr("Account", "Tài khoản"), "ic_account");
        add(25, tr("Voice typing", "Nhập bằng giọng nói"), "ic_voice_typing"); add(29, "Copilot", "ic_copilot_unselected");
        add(36, "Editor", "ic_editor_unselected"); add(37, tr("Image creator", "Tạo hình ảnh"), "ic_bing_image_create");
        add(40, tr("Share", "Chia sẻ"), "ic_share"); add(43, tr("Switch language", "Đổi ngôn ngữ"), "ic_home_languages");
        add(44, tr("Media", "Phương tiện"), "ic_sticker_sparkle"); add(45, "Rewards", "reward"); add(47, tr("Search", "Tìm kiếm"), "ic_search");
        add(ToolbarEditActions.SELECT_ALL, tr("Select all", "Chọn tất cả"), "morphe_toolbar_select_all");
        add(ToolbarEditActions.CLEAR_ALL, tr("Clear all", "Xóa tất cả"), "morphe_toolbar_clear_all");
        add(ToolbarEditActions.UNDO, tr("Undo", "Hoàn tác"), "morphe_toolbar_undo");
        add(ToolbarEditActions.REDO, tr("Redo", "Làm lại"), "morphe_toolbar_redo");
        add(ToolbarEditActions.SWITCH_KEYBOARD, tr("Switch keyboard", "Đổi bàn phím"), "morphe_toolbar_switch_keyboard");
        add(ToolbarEditActions.DELETE_WORD, tr("Delete word", "Xóa từ"), "morphe_toolbar_delete_word");
        add(ToolbarEditActions.COPY, tr("Copy", "Sao chép"), "morphe_toolbar_copy");
        add(ToolbarEditActions.CUT, tr("Cut", "Cắt"), "morphe_toolbar_cut");
        add(ToolbarEditActions.PASTE, tr("Paste", "Dán"), "morphe_toolbar_paste");
        add(ToolbarEditActions.WORD_LEFT, tr("Previous word", "Lùi 1 từ"), "morphe_toolbar_word_left");
        add(ToolbarEditActions.CHAR_LEFT, tr("Cursor left", "Lùi 1 ký tự"), "morphe_toolbar_char_left");
        add(ToolbarEditActions.CHAR_RIGHT, tr("Cursor right", "Tiến 1 ký tự"), "morphe_toolbar_char_right");
        add(ToolbarEditActions.WORD_RIGHT, tr("Next word", "Tiến 1 từ"), "morphe_toolbar_word_right");
        try {
            JSONArray saved = new JSONArray(preferences.getString("catalog", "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONObject item = saved.getJSONObject(i);
                int id = item.getInt("id");
                if (id != ToolbarSelection.MORE) catalog.put(id, new Item(id, item.getString("label"), item.optInt("icon")));
            }
        } catch (org.json.JSONException ignored) { /* Use native resource fallbacks. */ }
        // Keep an unknown saved entry visible so the user can remove it.
        for (int id : selected) if (!catalog.containsKey(id)) catalog.put(id, new Item(id, tr("Shortcut ", "Lối tắt ") + id, 0));
    }
    private void add(int id, String label, String icon) {
        catalog.put(id, new Item(id, label, getResources().getIdentifier(icon, "drawable", getPackageName())));
    }
}
