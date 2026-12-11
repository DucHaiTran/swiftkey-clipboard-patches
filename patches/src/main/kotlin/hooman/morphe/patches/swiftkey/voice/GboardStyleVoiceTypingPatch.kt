package hooman.morphe.patches.swiftkey.voice

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import hooman.morphe.patches.swiftkey.addLocalizedStrings
import hooman.morphe.patches.swiftkey.swiftKeyCompatibility
import org.w3c.dom.Element

private const val HOOKS = "Lapp/morphe/extension/swiftkey/VoiceTypingHooks;"
private const val SETTINGS_ACTIVITY = "app.morphe.extension.swiftkey.VoiceTypingSettingsActivity"
private const val KEYBOARD_SERVICE = "Lcom/touchtype/KeyboardService;"

// SwiftKey 9.13.19.3 (obfuscated names checked against the original ARM64 APK):
// w50/m1 is the voice typing view model, w50/r0 observes its state and writes the text,
// w50/t0 is "VoiceTypingPartialFragment", w50/d1 "VoiceTypingSegmentCompleted",
// w50/s0 "VoiceTypingOver", w50/o0 the interface both listening states implement and
// pz/eb the VoiceStopTrigger enum.
private const val VIEW_MODEL = "Lw50/m1;"
private const val OBSERVER = "Lw50/r0;"
private const val LISTENING = "Lw50/o0;"
private const val OVER = "Lw50/s0;"
private const val PARTIAL = "Lw50/t0;"
private const val SEGMENT = "Lw50/d1;"
private const val STARTING = "Lw50/f1;"
private const val PARTIAL_ERROR = "Lw50/e1;"
private const val STOP_TRIGGER = "Lpz/eb;"

private val updateSelection = Fingerprint(
    definingClass = KEYBOARD_SERVICE, name = "onUpdateSelection", returnType = "V",
    parameters = listOf("I", "I", "I", "I", "I", "I"),
)
private val startInput = Fingerprint(
    definingClass = KEYBOARD_SERVICE, name = "onStartInput", returnType = "V",
    parameters = listOf("Landroid/view/inputmethod/EditorInfo;", "Z"),
)
private val finishInput = Fingerprint(
    definingClass = KEYBOARD_SERVICE, name = "onFinishInput", returnType = "V", parameters = emptyList(),
)
private val keyboardCreate = Fingerprint(
    definingClass = KEYBOARD_SERVICE, name = "onCreate", returnType = "V", parameters = emptyList(),
)
private val voiceStart = Fingerprint(
    definingClass = VIEW_MODEL, returnType = "V", parameters = listOf("Landroidx/lifecycle/p0;"), strings = listOf("owner"),
)
private val voiceEnd = Fingerprint(
    definingClass = VIEW_MODEL, name = "T", returnType = "V", parameters = listOf("Z"),
)
private val voiceStop = Fingerprint(
    definingClass = VIEW_MODEL, returnType = "V", parameters = listOf(STOP_TRIGGER),
)
private const val TRANSLATOR_PANEL = "Lcom/touchtype/keyboard/view/translator/TranslatorLanguagePickerLayout;"
private val translatorAttached = Fingerprint(
    definingClass = TRANSLATOR_PANEL, name = "onAttachedToWindow", returnType = "V", parameters = emptyList(),
)
private val translatorDetached = Fingerprint(
    definingClass = TRANSLATOR_PANEL, name = "onDetachedFromWindow", returnType = "V", parameters = emptyList(),
)
private val translatorBox = Fingerprint(
    definingClass = "Lof0/z;", name = "<init>", returnType = "V",
)
private val voiceObserver = Fingerprint(
    definingClass = OBSERVER, name = "n", returnType = "V", parameters = listOf("Ljava/lang/Object;"), strings = listOf("value"),
)

private val keyboardTouch = Fingerprint(
    definingClass = "Lcom/touchtype/keyboard/view/frames/KeyboardFrame;", name = "dispatchTouchEvent", returnType = "Z",
    parameters = listOf("Landroid/view/MotionEvent;"),
)
// Creates the speech recogniser when the voice state becomes listening.
private val recogniserStart = Fingerprint(
    definingClass = "Lw50/o;", name = "n", returnType = "V", parameters = listOf("Ljava/lang/Object;"), strings = listOf("value"),
)
// Tells the toolbar model (rd0/c0) what is shown over the keyboard.
private val toolbarSuperlay = Fingerprint(
    definingClass = "Lhd0/l;", name = "g", returnType = "V", parameters = listOf("I", "Ljava/lang/Object;"), strings = listOf("state"),
)
// Stacks the keyboard's rows: toolbar, suggestions, keys, voice bar and so on.
private val keyboardRows = Fingerprint(
    definingClass = "Loe0/m0;", name = "j", returnType = "Ljava/lang/Object;", strings = listOf("constraints", "suppliers"),
)

private fun typeOf(instruction: Any?): String? =
    ((instruction as? ReferenceInstruction)?.reference as? TypeReference)?.type

private val voiceTypingResources = resourcePatch {
    compatibleWith(swiftKeyCompatibility)
    execute {
        addLocalizedStrings(mapOf(
            "morphe_voice_typing_title" to ("Voice and translation" to "Giọng nói và dịch"),
            "morphe_voice_typing_summary" to ("Spoken punctuation, stop after sending, microphone in Translator" to
                "Đọc dấu câu, tự dừng sau khi gửi, micro trong Dịch thuật"),
        ))
        get("res/drawable/morphe_voice_typing_icon.xml").apply { parentFile.mkdirs() }.writeText("""
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="24dp" android:height="24dp"
                android:viewportWidth="24" android:viewportHeight="24">
                <path android:fillColor="?android:attr/textColorPrimary"
                    android:pathData="M12,14c1.66,0 3,-1.34 3,-3V5c0,-1.66 -1.34,-3 -3,-3S9,3.34 9,5v6c0,1.66 1.34,3 3,3zM17.3,11c0,3 -2.54,5.1 -5.3,5.1S6.7,14 6.7,11H5c0,3.41 2.72,6.23 6,6.72V21h2v-3.28c3.28,-0.48 6,-3.3 6,-6.72h-1.7z"/>
            </vector>
        """.trimIndent())
        // SwiftKey's own animated voice microphone over the translator box's button, transparent until used.
        document("res/layout/keyboard_text_field_layout.xml").use { doc ->
            val button = doc.getElementsByTagName("com.google.android.material.button.MaterialButton").let { list ->
                (0 until list.length).map { list.item(it) as Element }
                    .singleOrNull { it.getAttribute("android:id") == "@id/keyboard_text_field_search_button" }
            } ?: throw PatchException("SwiftKey's text box layout changed")
            button.parentNode.insertBefore(doc.createElement("com.swiftkey.voice.LottieVoiceMicrophoneView").apply {
                setAttribute("android:id", "@+id/morphe_translator_mic")
                setAttribute("android:layout_width", "0.0dip")
                setAttribute("android:layout_height", "0.0dip")
                setAttribute("android:alpha", "0.0")
                setAttribute("android:scaleType", "centerCrop")
                setAttribute("android:importantForAccessibility", "no")
                setAttribute("app:layout_constraintTop_toTopOf", "parent")
                setAttribute("app:layout_constraintBottom_toBottomOf", "parent")
                setAttribute("app:layout_constraintEnd_toEndOf", "parent")
                setAttribute("app:layout_constraintDimensionRatio", "W,1:1")
                setAttribute("app:lottie_rawRes", "@raw/voice_lines")
            }, button.nextSibling)
        }
        document("AndroidManifest.xml").use { doc ->
            val apps = doc.getElementsByTagName("application")
            if (apps.length != 1) throw PatchException("Expected one SwiftKey application")
            apps.item(0).appendChild(doc.createElement("activity").apply {
                setAttribute("android:name", SETTINGS_ACTIVITY)
                setAttribute("android:exported", "false")
                setAttribute("android:label", "@string/morphe_voice_typing_title")
                setAttribute("android:theme", "@android:style/Theme.Material.NoActionBar")
                setAttribute("android:parentActivityName", "com.touchtype.materialsettingsx.NavigationActivity")
            })
        }
        document("res/xml/prefsx_home_screen.xml").use { doc ->
            val root = doc.documentElement
            val anchor = (0 until root.childNodes.length).mapNotNull { root.childNodes.item(it) as? Element }
                .singleOrNull { it.getAttribute("android:key") == "@string/pref_home_launch_layout_and_keys_prefs" }
                ?: throw PatchException("SwiftKey layout/settings preference changed")
            root.insertBefore(doc.createElement("Preference").apply {
                setAttribute("android:key", "morphe_voice_typing")
                setAttribute("android:title", "@string/morphe_voice_typing_title")
                setAttribute("android:summary", "@string/morphe_voice_typing_summary")
                setAttribute("android:icon", "@drawable/morphe_voice_typing_icon")
                setAttribute("android:persistent", "false")
                appendChild(doc.createElement("intent").apply {
                    setAttribute("android:targetPackage", "com.touchtype.swiftkey")
                    setAttribute("android:targetClass", SETTINGS_ACTIVITY)
                })
            }, anchor.nextSibling)
        }
    }
}

@Suppress("unused")
val gboardStyleVoiceTypingPatch = bytecodePatch(
    name = "Gboard-style voice typing",
    description = "Stops voice typing when a messaging app clears the text field after you tap send, without " +
        "re-inserting the sent words, and when you press any key. Adds a microphone to SwiftKey's translator " +
        "box, as in Gboard: spoken words appear in the box and SwiftKey types the translation. Saying " +
        "\"chấm\" or \"phẩy\" and pausing types the mark. Touching the text stops listening. Keeps the toolbar above the voice bar and translator.",
) {
    compatibleWith(swiftKeyCompatibility)
    dependsOn(voiceTypingResources)
    extendWith("extensions/swiftkey.mpe")

    execute {
        keyboardCreate.method.addInstructions(0, "invoke-static {p0}, $HOOKS->start(Ljava/lang/Object;)V")

        // A tap on the app's text field (as to move the cursor) stops listening, like a key.
        mutableClassDefBy(KEYBOARD_SERVICE).apply {
            if (methods.any { it.name == "onViewClicked" }) throw PatchException("SwiftKey already handles text field taps")
            val superclass = superclass ?: throw PatchException("KeyboardService has no superclass")
            methods.add(MutableMethod(ImmutableMethod(
                KEYBOARD_SERVICE, "onViewClicked", listOf(ImmutableMethodParameter("Z", emptySet(), null)), "V",
                AccessFlags.PUBLIC.value, emptySet(), emptySet(),
                ImmutableMethodImplementation(2, emptyList(), emptyList(), emptyList()),
            )).apply {
                addInstructions(0, """
                    invoke-static {}, $HOOKS->onViewClicked()V
                    invoke-super {p0, p1}, $superclass->onViewClicked(Z)V
                    return-void
                """)
            })
        }
        updateSelection.method.addInstructions(
            0,
            "invoke-static/range {p0 .. p6}, $HOOKS->onUpdateSelection(Ljava/lang/Object;IIIIII)V",
        )
        startInput.method.addInstructions(
            0, "invoke-static {p0, p1, p2}, $HOOKS->onStartInput(Ljava/lang/Object;Landroid/view/inputmethod/EditorInfo;Z)V",
        )
        finishInput.method.addInstructions(0, "invoke-static {}, $HOOKS->onFinishInput()V")
        voiceStart.method.addInstructions(0, "invoke-static/range {p0 .. p0}, $HOOKS->attach(Ljava/lang/Object;)V")

        // Panel closing (T): tell the hooks whether SwiftKey is about to commit unfinished words, which
        // it does for the same two states, so they can be dropped when the app emptied the field.
        voiceEnd.method.apply {
            val first = getInstruction(0)
            if (first.opcode != Opcode.MOVE_OBJECT_FROM16 ||
                (first as OneRegisterInstruction).registerA != 0
            ) {
                throw PatchException("Voice panel close method changed")
            }
            addInstructions(
                1,
                """
                    iget-object v1, v0, $VIEW_MODEL->o:Landroidx/lifecycle/b1;
                    invoke-virtual {v1}, Landroidx/lifecycle/x0;->d()Ljava/lang/Object;
                    move-result-object v1
                    instance-of v2, v1, $PARTIAL
                    instance-of v1, v1, $PARTIAL_ERROR
                    or-int/2addr v1, v2
                    invoke-static {v0, v1}, $HOOKS->detach(Ljava/lang/Object;Z)V
                """,
            )
        }

        translatorAttached.method.addInstructions(
            0, "invoke-static/range {p0 .. p0}, $HOOKS->translatorShown(Ljava/lang/Object;)V",
        )
        translatorDetached.method.addInstructions(
            0, "invoke-static/range {p0 .. p0}, $HOOKS->translatorHidden(Ljava/lang/Object;)V",
        )

        // A touch on any key stops listening before the key acts.
        keyboardTouch.method.addInstructions(
            0, "invoke-static {p1}, $HOOKS->onKeyboardTouch(Landroid/view/MotionEvent;)V",
        )

        // Recognised text goes through a listener that turns spoken punctuation words into marks.
        recogniserStart.method.apply {
            val set = instructions.toList().withIndex().filter {
                ((it.value as? ReferenceInstruction)?.reference as? MethodReference)?.name == "setRecognitionListener"
            }.singleOrNull() ?: throw PatchException("Voice recogniser start changed")
            val listener = (set.value as FiveRegisterInstruction).registerD
            addInstructions(
                set.index,
                """
                    invoke-static {v$listener}, $HOOKS->recognitionListener(Landroid/speech/RecognitionListener;)Landroid/speech/RecognitionListener;
                    move-result-object v$listener
                """,
            )
        }

        // The toolbar stays while the voice bar or the translator is open, above it.
        toolbarSuperlay.method.apply {
            val hidden = instructions.toList().withIndex().filter {
                it.value.opcode == Opcode.SGET_OBJECT &&
                    ((it.value as ReferenceInstruction).reference as? FieldReference)?.type == "Lza0/c;"
            }.singleOrNull() ?: throw PatchException("Toolbar visibility changed")
            addInstructions(
                hidden.index,
                """
                    invoke-static {p2}, $HOOKS->superlayForToolbar(Ljava/lang/Object;)Ljava/lang/Object;
                    move-result-object p2
                """,
            )
        }
        keyboardRows.method.apply {
            val rows = instructions.toList().withIndex().filter {
                it.value.opcode == Opcode.IGET_OBJECT &&
                    ((it.value as ReferenceInstruction).reference as? FieldReference)?.type == "Ljava/util/List;"
            }.singleOrNull() ?: throw PatchException("Keyboard rows changed")
            val register = (rows.value as OneRegisterInstruction).registerA
            // p1 holds the ids of the rows shown.
            addInstructions(
                rows.index + 1,
                """
                    invoke-static {v$register, p1}, $HOOKS->keyboardRows(Ljava/util/List;Ljava/util/List;)Ljava/util/List;
                    move-result-object v$register
                """,
            )
        }

        // The theme given to the translator box, for the colours of the microphone.
        translatorBox.method.addInstructions(
            0, "invoke-static/range {p3 .. p3}, $HOOKS->translatorTheme(Ljava/lang/Object;)V",
        )

        // SwiftKey's translator text box: its spare end button becomes a microphone.
        translatorBox.method.apply {
            val end = instructions.toList().indexOfLast { it.opcode == Opcode.RETURN_VOID }
            if (end < 0) throw PatchException("Translator text box constructor changed")
            addInstructions(
                end,
                """
                    invoke-virtual {p0}, Lof0/z;->getBinding()Loa0/g;
                    move-result-object v0
                    iget-object v1, v0, Loa0/g;->f:Lcom/google/android/material/button/MaterialButton;
                    iget-object v2, v0, Loa0/g;->d:Lcom/touchtype/keyboard/toolbar/keyboardtextfield/KeyboardTextFieldEditText;
                    invoke-static {p0, v1, v2}, $HOOKS->translatorBox(Ljava/lang/Object;Landroid/view/View;Landroid/widget/EditText;)V
                """,
            )
        }

        // Stop: skip committing the unfinished words when the hooks asked for it.
        voiceStop.method.apply {
            val list = instructions.toList()
            if (list.getOrNull(3)?.opcode != Opcode.CHECK_CAST) throw PatchException("Voice stop method changed")
            val overIndex = list.indexOfFirst { it.opcode == Opcode.NEW_INSTANCE && typeOf(it) == OVER }
            val skipTarget = overIndex - 1
            if (overIndex < 0 || list[skipTarget].opcode != Opcode.MOVE_OBJECT) {
                throw PatchException("Voice stop method changed: no commit-free path")
            }
            addInstructions(
                4,
                """
                    invoke-static {}, $HOOKS->consumeDrop()Z
                    move-result v2
                    if-nez v2, :morphe_skip_commit
                """,
                ExternalLabel("morphe_skip_commit", getInstruction(skipTarget)),
            )
            // Already stopped (a key was touched): the typed key must not stop it again, which would play
            // the closing animation.
            addInstructionsWithLabels(
                0,
                """
                    iget-object v0, p0, $VIEW_MODEL->o:Landroidx/lifecycle/b1;
                    invoke-virtual {v0}, Landroidx/lifecycle/x0;->d()Ljava/lang/Object;
                    move-result-object v0
                    instance-of v0, v0, $OVER
                    if-eqz v0, :morphe_stop
                    return-void
                """,
                ExternalLabel("morphe_stop", getInstruction(0)),
            )
        }

        voiceObserver.method.apply {
            addInstructionsWithLabels(
                0,
                """
                    instance-of v0, p1, $LISTENING
                    instance-of v1, p1, $STARTING
                    or-int/2addr v0, v1
                    invoke-static {v0}, $HOOKS->onVoiceState(Z)V
                    instance-of v0, p1, $SEGMENT
                    if-eqz v0, :morphe_whole
                    invoke-static {p1}, $HOOKS->splitSegment(Ljava/lang/Object;)[Ljava/lang/Object;
                    move-result-object v0
                    if-eqz v0, :morphe_whole
                    const/4 v1, 0x0
                    aget-object v1, v0, v1
                    invoke-virtual {p0, v1}, $OBSERVER->n(Ljava/lang/Object;)V
                    const/4 v1, 0x1
                    aget-object p1, v0, v1
                """,
                ExternalLabel("morphe_whole", getInstruction(0)),
            )
        }
    }
}
