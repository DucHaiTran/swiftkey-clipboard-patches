package app.morphe.extension.swiftkey;

import android.text.InputType;
import android.util.Log;
import android.view.inputmethod.EditorInfo;

/**
 * Some apps (Shopee's search box) give their text box the input class TYPE_NULL with text flags
 * set. SwiftKey then takes it for a raw key field and hides the toolbar, the suggestions and voice
 * typing; Gboard shows them. A field that sets flags or an action still edits text, so it is given the
 * text class. A plain TYPE_NULL field (terminals) stays as it is.
 */
public final class TextFieldType {
    private TextFieldType() {}

    /** KeyboardService.onStartInput and onStartInputView, before SwiftKey reads the field. */
    public static void fix(EditorInfo info) {
        if (info == null) return;
        int fixed = fixedType(info.inputType, info.imeOptions);
        if (fixed == info.inputType) return;
        Log.i("MorpheField", "text box without an input class in " + info.packageName + ": 0x"
            + Integer.toHexString(info.inputType) + " -> 0x" + Integer.toHexString(fixed));
        info.inputType = fixed;
    }

    /** SwiftKey's caps modes (dc0.m2.e): 1 none, 2 characters, 3 words, 4 sentences. */
    static final int CAPS_NONE = 1, CAPS_SENTENCES = 4;

    /**
     * SwiftKey capitalises sentences in any multi-line text box, even when the app does not ask for
     * it (a terminal sets only TYPE_TEXT_FLAG_MULTI_LINE). Gboard capitalises only when the field sets
     * a CAP flag or is a message, subject or web text box; do the same.
     * dc0.m2.M, right after it picks the mode.
     */
    public static int capsMode(int mode, EditorInfo info) {
        if (info == null) return mode;
        int fixed = terminal(info) ? (mode == CAPS_SENTENCES || mode == 3 ? CAPS_NONE : mode)
            : capsMode(mode, info.inputType);
        if (fixed != mode) Log.i("MorpheField", "no capitals asked for in " + info.packageName + ": 0x"
            + Integer.toHexString(info.inputType));
        return fixed;
    }

    static int capsMode(int mode, int inputType) {
        if (mode != CAPS_SENTENCES) return mode;
        if ((inputType & InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0) return mode;
        switch (inputType & InputType.TYPE_MASK_VARIATION) {
            case InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE:
            case InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE:
            case InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT:
                return mode;
            // Web pages (WebView, Chrome) set CAP_SENTENCES themselves unless the page turns capitals off,
            // as terminals (xterm.js: autocapitalize="off") do; without the flag, no capitals.
            default:
                return CAPS_NONE;
        }
    }

    /** Apps whose web terminal takes typed commands: Orca (Harry's and the public build). */
    private static final String[] TERMINAL_APPS = {"com.stably.orca.mobile", "dev.orca.app"};

    /**
     * A terminal in these apps: a text box with autocorrect off (the chat box keeps it on), or one that
     * asks for no suggestions.
     */
    static boolean terminal(EditorInfo info) {
        if (info.packageName == null) return false;
        boolean app = false;
        for (String prefix : TERMINAL_APPS) app |= info.packageName.startsWith(prefix);
        return app && terminalField(info.inputType);
    }

    static boolean terminalField(int inputType) {
        if ((inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false;
        if ((inputType & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0) return true;
        return (inputType & InputType.TYPE_TEXT_FLAG_AUTO_CORRECT) == 0
            && (inputType & InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) == 0;
    }

    static int fixedType(int inputType, int imeOptions) {
        if ((inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_NULL) return inputType;
        int flags = inputType & InputType.TYPE_MASK_FLAGS;
        int action = imeOptions & EditorInfo.IME_MASK_ACTION;
        if (flags == 0 && (action == EditorInfo.IME_ACTION_UNSPECIFIED || action == EditorInfo.IME_ACTION_NONE)) {
            return inputType;
        }
        // Keep the text flags the app asked for; the variation bits mean nothing without a class.
        return InputType.TYPE_CLASS_TEXT | flags;
    }
}
