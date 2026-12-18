package app.morphe.extension.swiftkey;

import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.inputmethod.InputConnection;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Toolbar shortcuts that edit the text field directly: select all, clear all, undo and redo; and one that
 * switches to another keyboard ({@link KeyboardSwitch}). SwiftKey's
 * toolbar items share one interface (xd0.g in 9.13.19.3: getItemId, g caption, d icon, c click, i
 * available); these are proxies of it, added to SwiftKey's item list so they work like its own items, in
 * the toolbar, More options, the drag panel and the toolbar editor.
 */
public final class ToolbarEditActions {
    private static final String TAG = "MorpheToolbar";
    static final int SELECT_ALL = 900, CLEAR_ALL = 901, UNDO = 902, REDO = 903, SWITCH_KEYBOARD = 904, DELETE_WORD = 905,
        COPY = 906, CUT = 907, PASTE = 908, WORD_LEFT = 909, CHAR_LEFT = 910, CHAR_RIGHT = 911, WORD_RIGHT = 912;
    private static final int[] IDS = {SELECT_ALL, CLEAR_ALL, UNDO, REDO, SWITCH_KEYBOARD, DELETE_WORD, COPY, CUT, PASTE,
        WORD_LEFT, CHAR_LEFT, CHAR_RIGHT, WORD_RIGHT};

    /** Shortcuts that repeat while held in the toolbar. */
    static boolean repeats(int id) {
        return id == DELETE_WORD || id == UNDO || id == REDO || (id >= WORD_LEFT && id <= WORD_RIGHT);
    }
    private static Object[] items;
    private static Class<?> itemType;

    private ToolbarEditActions() {}

    /** Appends the edit shortcuts SwiftKey's ordered items do not have yet. */
    static void addTo(List<Object> available) {
        try {
            if (available.isEmpty()) return;
            Object[] proxies = proxies(available.get(0));
            if (proxies == null) return;
            List<Integer> ids = new ArrayList<>();
            for (Object item : available) ids.add(ToolbarBridge.itemId(item));
            for (int index = 0; index < IDS.length; index++) {
                if (!ids.contains(IDS[index])) available.add(proxies[index]);
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not add the edit shortcuts", error);
        }
    }

    private static Object[] proxies(Object sample) {
        if (items != null) return items;
        Class<?> type = interfaceOf(sample.getClass());
        if (type == null) return null;
        itemType = type;
        Object[] created = new Object[IDS.length];
        for (int index = 0; index < IDS.length; index++) {
            int id = IDS[index];
            created[index] = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (proxy, method, arguments) -> answer(proxy, id, method, arguments));
        }
        items = created;
        return items;
    }

    /** The toolbar item interface: the one with getItemId(). */
    private static Class<?> interfaceOf(Class<?> type) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            for (Class<?> candidate : current.getInterfaces()) {
                try {
                    if (candidate.getMethod("getItemId").getReturnType() == int.class) return candidate;
                } catch (NoSuchMethodException ignored) {
                }
            }
        }
        return null;
    }

    private static Object answer(Object proxy, int id, Method method, Object[] arguments) {
        Class<?> result = method.getReturnType();
        switch (method.getName()) {
            case "equals": return proxy == arguments[0];
            case "hashCode": return id;
            case "toString": return "MorpheEditAction(" + id + ")";
            case "getItemId": return id;
            case "getContentDescription": return caption(id);
            default: break;
        }
        boolean none = arguments == null || arguments.length == 0;
        if (result == String.class && none) return caption(id);
        if (result == int.class && none) return icon(id);
        if (result == boolean.class) {
            // b(f): a long press, not handled; e() and i(): shown and available.
            return none;
        }
        if (result == void.class && !none) {
            perform(id);
            return null;
        }
        if (result.isEnum()) return editorTelemetryName(result);
        if (java.util.Collection.class.isAssignableFrom(result)) return Collections.emptyList();
        return null;
    }

    /** SwiftKey names a toolbar item for its usage events; EDITOR is the nearest. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object editorTelemetryName(Class<?> type) {
        Object[] constants = type.getEnumConstants();
        for (Object constant : constants) if ("EDITOR".equals(((Enum) constant).name())) return constant;
        return constants.length > 0 ? constants[0] : null;
    }

    private static Context context() {
        try {
            return (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
        } catch (ReflectiveOperationException | RuntimeException error) {
            return null;
        }
    }

    static String caption(int id) {
        Context context = context();
        if (context == null) return "";
        switch (id) {
            case SELECT_ALL: return Texts.tr(context, "Select all", "Chọn tất cả");
            case CLEAR_ALL: return Texts.tr(context, "Clear all", "Xóa tất cả");
            case UNDO: return Texts.tr(context, "Undo", "Hoàn tác");
            case REDO: return Texts.tr(context, "Redo", "Làm lại");
            case SWITCH_KEYBOARD: return Texts.tr(context, "Switch keyboard", "Đổi bàn phím");
            case DELETE_WORD: return Texts.tr(context, "Delete word", "Xóa từ");
            case COPY: return Texts.tr(context, "Copy", "Sao chép");
            case CUT: return Texts.tr(context, "Cut", "Cắt");
            case PASTE: return Texts.tr(context, "Paste", "Dán");
            case WORD_LEFT: return Texts.tr(context, "Previous word", "Lùi 1 từ");
            case CHAR_LEFT: return Texts.tr(context, "Cursor left", "Lùi 1 ký tự");
            case CHAR_RIGHT: return Texts.tr(context, "Cursor right", "Tiến 1 ký tự");
            case WORD_RIGHT: return Texts.tr(context, "Next word", "Tiến 1 từ");
            default: return "";
        }
    }

    private static int icon(int id) {
        Context context = context();
        if (context == null) return 0;
        String name;
        switch (id) {
            case SELECT_ALL: name = "morphe_toolbar_select_all"; break;
            case CLEAR_ALL: name = "morphe_toolbar_clear_all"; break;
            case UNDO: name = "morphe_toolbar_undo"; break;
            case SWITCH_KEYBOARD: name = "morphe_toolbar_switch_keyboard"; break;
            case DELETE_WORD: name = "morphe_toolbar_delete_word"; break;
            case COPY: name = "morphe_toolbar_copy"; break;
            case CUT: name = "morphe_toolbar_cut"; break;
            case PASTE: name = "morphe_toolbar_paste"; break;
            case WORD_LEFT: name = "morphe_toolbar_word_left"; break;
            case CHAR_LEFT: name = "morphe_toolbar_char_left"; break;
            case CHAR_RIGHT: name = "morphe_toolbar_char_right"; break;
            case WORD_RIGHT: name = "morphe_toolbar_word_right"; break;
            default: name = "morphe_toolbar_redo"; break;
        }
        int icon = context.getResources().getIdentifier(name, "drawable", "com.touchtype.swiftkey");
        return icon != 0 ? icon : context.getResources().getIdentifier(name, "drawable", context.getPackageName());
    }

    static void perform(int id) {
        InputMethodService service = VoiceTypingHooks.inputService();
        InputConnection connection = service == null ? null : service.getCurrentInputConnection();
        Log.i(TAG, "edit shortcut " + id + (connection == null ? ", no text field" : ""));
        if (id == SWITCH_KEYBOARD) {
            VoiceTypingHooks.stopListening("switching keyboard");
            KeyboardSwitch.switchKeyboard(service);
            return;
        }
        if (connection == null) return;
        VoiceTypingHooks.stopListening("edit shortcut");
        try {
            switch (id) {
                case SELECT_ALL:
                    connection.finishComposingText();
                    connection.performContextMenuAction(android.R.id.selectAll);
                    break;
                case COPY:
                    connection.performContextMenuAction(android.R.id.copy);
                    break;
                case CUT:
                    connection.performContextMenuAction(android.R.id.cut);
                    break;
                case PASTE:
                    connection.finishComposingText();
                    connection.performContextMenuAction(android.R.id.paste);
                    break;
                case CHAR_LEFT:
                case CHAR_RIGHT:
                    connection.finishComposingText();
                    sendKey(connection, id == CHAR_LEFT ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT);
                    break;
                case WORD_LEFT:
                case WORD_RIGHT:
                    // Ctrl+arrow: a word at a time in text fields, browsers and terminals.
                    connection.finishComposingText();
                    sendChord(connection, id == WORD_LEFT ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT, false);
                    break;
                case CLEAR_ALL:
                    clearAll(connection);
                    break;
                case DELETE_WORD:
                    deleteWord(connection);
                    break;
                case UNDO:
                    connection.finishComposingText();
                    sendChord(connection, KeyEvent.KEYCODE_Z, false);
                    break;
                case REDO:
                    connection.finishComposingText();
                    sendChord(connection, KeyEvent.KEYCODE_Z, true);
                    break;
                default:
                    break;
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not run the edit shortcut", error);
        }
    }

    /** Deletes the selection, or the word (or run of symbols) before the cursor with the spaces after it. */
    static boolean deleteWord(InputConnection connection) {
        connection.beginBatchEdit();
        try {
            connection.finishComposingText();
            CharSequence selected = connection.getSelectedText(0);
            if (selected != null && selected.length() > 0) return connection.commitText("", 1);
            int count = wordDeleteLength(connection.getTextBeforeCursor(256, 0));
            return count > 0 && connection.deleteSurroundingText(count, 0);
        } finally {
            connection.endBatchEdit();
        }
    }

    static int wordDeleteLength(CharSequence before) {
        if (before == null) return 0;
        int end = before.length();
        int index = end;
        while (index > 0 && Character.isWhitespace(before.charAt(index - 1))) index--;
        if (index == 0) return end;
        boolean word = isWordCodePoint(Character.codePointBefore(before, index));
        while (index > 0) {
            int cp = Character.codePointBefore(before, index);
            if (Character.isWhitespace(cp) || isWordCodePoint(cp) != word) break;
            index -= Character.charCount(cp);
        }
        return end - index;
    }

    private static boolean isWordCodePoint(int cp) {
        if (Character.isLetterOrDigit(cp) || cp == '_') return true;
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
            || type == Character.ENCLOSING_MARK;
    }

    static boolean clearAll(InputConnection connection) {
        connection.beginBatchEdit();
        try {
            connection.finishComposingText();
            CharSequence before = connection.getTextBeforeCursor(100_000, 0);
            CharSequence after = connection.getTextAfterCursor(100_000, 0);
            CharSequence selected = connection.getSelectedText(0);
            if (selected != null && selected.length() > 0) connection.commitText("", 1);
            int b = before == null ? 0 : before.length();
            int a = after == null ? 0 : after.length();
            return (b == 0 && a == 0) || connection.deleteSurroundingText(b, a);
        } finally {
            connection.endBatchEdit();
        }
    }

    static boolean sendKey(InputConnection connection, int keyCode) {
        long now = SystemClock.uptimeMillis();
        boolean handled = connection.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0));
        return connection.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0)) && handled;
    }

    /** Ctrl+Z, or Ctrl+Shift+Z: undo and redo in text fields and browsers. */
    static boolean sendChord(InputConnection connection, int keyCode, boolean shift) {
        long now = SystemClock.uptimeMillis();
        int ctrl = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
        int meta = ctrl | (shift ? KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON : 0);
        boolean handled = connection.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CTRL_LEFT, 0, ctrl));
        if (shift) connection.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, 0, meta));
        try {
            handled &= connection.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta));
            handled &= connection.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, meta));
        } finally {
            if (shift) connection.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT, 0, ctrl));
            connection.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CTRL_LEFT, 0));
        }
        return handled;
    }
}
