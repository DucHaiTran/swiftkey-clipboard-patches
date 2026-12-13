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
