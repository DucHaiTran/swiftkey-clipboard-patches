package hooman.morphe.patches.swiftkey.misc

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import hooman.morphe.patches.swiftkey.swiftKeyCompatibility

private const val KEYBOARD_SERVICE = "Lcom/touchtype/KeyboardService;"
private const val FIX = "Lapp/morphe/extension/swiftkey/TextFieldType;->fix(Landroid/view/inputmethod/EditorInfo;)V"

private val startInputFingerprint = Fingerprint(
    definingClass = KEYBOARD_SERVICE, name = "onStartInput", returnType = "V",
    parameters = listOf("Landroid/view/inputmethod/EditorInfo;", "Z"),
)
private val startInputViewFingerprint = Fingerprint(
    definingClass = KEYBOARD_SERVICE, name = "onStartInputView", returnType = "V",
    parameters = listOf("Landroid/view/inputmethod/EditorInfo;", "Z"),
)

@Suppress("unused")
val textFieldTypePatch = bytecodePatch(
    name = "Toolbar in text boxes without an input type",
    description = "Shows the toolbar, suggestions and voice typing in text boxes that declare no input " +
        "class but still edit text, such as Shopee's search box, as Gboard does.",
) {
    compatibleWith(swiftKeyCompatibility)
    extendWith("extensions/swiftkey.mpe")
    execute {
        for (fingerprint in listOf(startInputFingerprint, startInputViewFingerprint)) {
            fingerprint.method.addInstructions(0, "invoke-static {p1}, $FIX")
        }
    }
}
