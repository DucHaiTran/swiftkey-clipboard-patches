package hooman.morphe.patches.swiftkey.misc

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import hooman.morphe.patches.swiftkey.swiftKeyCompatibility

private const val SHIFT_STATE = "Ldc0/m2;"
private const val CAPS_MODE = "Lapp/morphe/extension/swiftkey/TextFieldType;->capsMode(ILandroid/view/inputmethod/EditorInfo;)I"

// Picks the caps mode (field e) from the field's input type when a text box gets focus.
private val capsModeFingerprint = Fingerprint(
    definingClass = SHIFT_STATE, name = "M", returnType = "V",
    parameters = listOf("Landroid/view/inputmethod/EditorInfo;", "Lth0/b;", "Z"),
)

@Suppress("unused")
val capitalizationPatch = bytecodePatch(
    name = "Capitalize only where the app asks",
    description = "Stops capitalising the first letter in multi-line boxes that do not ask for it, " +
        "such as terminals, as Gboard does.",
) {
    compatibleWith(swiftKeyCompatibility)
    extendWith("extensions/swiftkey.mpe")
    execute {
        val method = capsModeFingerprint.method
        // The first write of the mode: iput p3, p0, Ldc0/m2;->e:I. p1 is still the EditorInfo there.
        val index = method.implementation!!.instructions.indexOfFirst {
            it.opcode == Opcode.IPUT && ((it as ReferenceInstruction).reference as FieldReference).let { f ->
                f.definingClass == SHIFT_STATE && f.name == "e" && f.type == "I"
            }
        }
        if (index < 0) throw PatchException("caps mode write not found")
        method.addInstructions(index + 1, """
            invoke-static {p3, p1}, $CAPS_MODE
            move-result p3
            iput p3, p0, $SHIFT_STATE->e:I
        """)
    }
}
