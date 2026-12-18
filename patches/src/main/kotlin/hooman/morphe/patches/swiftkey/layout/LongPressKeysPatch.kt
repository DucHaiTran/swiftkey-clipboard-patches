package hooman.morphe.patches.swiftkey.layout

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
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

private const val HINTS = "Lapp/morphe/extension/swiftkey/KeyHints;"
private const val BUILDER = "Lmc0/o1;"
private const val KEY = "Lhj0/f;"
private const val SETTINGS_ACTIVITY = "app.morphe.extension.swiftkey.KeySettingsActivity"

// Builds one key (labels, long-press characters, small hint) from the layout file.
private val buildKeyFingerprint = Fingerprint(
    definingClass = "Lmc0/h1;", name = "d", returnType = "Lmc0/q1;",
    parameters = listOf(KEY, "Lmc0/r1;", "Ljava/util/Locale;", "Ljava/util/function/Supplier;"),
)

// Builds the keyboard's keys; passes the phone's locale (l50.h.c) to the key builder for the currency.
private val buildKeyboardFingerprint = Fingerprint(
    definingClass = "Lmb0/d1;", name = "b", returnType = "Lmb0/r0;",
)

// Finds or builds a keyboard, keeping built ones in a cache (k50.c, its map k50.b).
private val keyboardCacheFingerprint = Fingerprint(
    definingClass = "Lcb0/m1;", name = "E", returnType = "Lmb0/r0;",
)

// SwiftKey's settings listener: rebuilds the keyboard when a keyboard setting changes.
private val keyboardSettingsListenerFingerprint = Fingerprint(
    definingClass = "Lmb0/f0;", name = "onSharedPreferenceChanged", returnType = "V",
    parameters = listOf("Landroid/content/SharedPreferences;", "Ljava/lang/String;"),
)

// Drops a key's small characters unless "Long-press symbols" is on or the layout always shows them.
private val hideHintsFingerprint = Fingerprint(
    definingClass = "Lmb0/e1;", name = "c", returnType = "Lhj0/f;",
    parameters = listOf(KEY, "Z", "Lhj0/c;"),
)

private fun MethodReference.isKeyBuilder() =
    definingClass == "Lmc0/h1;" && name == "d" && returnType == "Lmc0/q1;"

private val longPressKeysResources = resourcePatch {
    compatibleWith(swiftKeyCompatibility)
    execute {
        addLocalizedStrings(mapOf(
            "morphe_keys_title" to ("Long-press keys" to "Phím nhấn giữ"),
            "morphe_keys_summary" to ("Symbols before tone marks or no tone marks, two characters on each key" to
                "Ký hiệu trước dấu thanh hoặc tắt dấu thanh, hai ký tự trên mỗi phím"),
        ))
        get("res/drawable/morphe_keys_icon.xml").apply { parentFile.mkdirs() }.writeText("""
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="24dp" android:height="24dp"
                android:viewportWidth="24" android:viewportHeight="24">
                <path android:fillColor="?android:attr/textColorPrimary" android:fillType="evenOdd"
                    android:pathData="M5,3h14a2,2 0 0 1 2,2v14a2,2 0 0 1 -2,2H5a2,2 0 0 1 -2,-2V5a2,2 0 0 1 2,-2zM5,5v14h14V5zM7,7h3v1.5H7zM14,7h3v1.5h-3zM10.5,10h3l2,7h-2l-0.45,-1.6h-2.1L10.5,17h-2zM11.4,13.9h1.2L12,11.8z"/>
            </vector>
        """.trimIndent())
        document("AndroidManifest.xml").use { doc ->
            val apps = doc.getElementsByTagName("application")
            if (apps.length != 1) throw PatchException("Expected one SwiftKey application")
            apps.item(0).appendChild(doc.createElement("activity").apply {
                setAttribute("android:name", SETTINGS_ACTIVITY)
                setAttribute("android:exported", "false")
                setAttribute("android:label", "@string/morphe_keys_title")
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
                setAttribute("android:key", "morphe_keys")
                setAttribute("android:title", "@string/morphe_keys_title")
                setAttribute("android:summary", "@string/morphe_keys_summary")
                setAttribute("android:icon", "@drawable/morphe_keys_icon")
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
val longPressKeysPatch = bytecodePatch(
    name = "Long-press symbols",
    description = "Gives every letter key of the English and Vietnamese layouts two long-press characters, " +
        "including { } [ ] \\ | ` ~, shows both on the key, shows the currency of the keyboard's language " +
        "and can put symbols before Vietnamese tone marks or leave the marks out.",
) {
    compatibleWith(swiftKeyCompatibility)
    dependsOn(longPressKeysResources)
    extendWith("extensions/swiftkey.mpe")
    execute {
        // 1. Long-press characters and hint, just before the key is made from its builder.
        buildKeyFingerprint.method.apply {
            val list = instructions.toList()
            val create = list.indexOfLast {
                it.opcode == Opcode.NEW_INSTANCE &&
                    ((it as ReferenceInstruction).reference as TypeReference).type == "Lmc0/q1;"
            }
            if (create < 0) throw PatchException("key creation not found")
            val init = list.drop(create).first {
                it.opcode == Opcode.INVOKE_DIRECT && ((it as ReferenceInstruction).reference as MethodReference)
                    .let { m -> m.definingClass == "Lmc0/q1;" && m.name == "<init>" }
            } as FiveRegisterInstruction
            val builder = init.registerD
            val created = (list[create] as OneRegisterInstruction).registerA
            val scratch = (0..15).filter { it != builder && it != created }.take(5)
            if (scratch.size < 5 || implementation!!.registerCount - parameters.size <= scratch.max()) {
                throw PatchException("no room for the key hook")
            }
            val (key, currency, built, popups, hint) = scratch
            addInstructions(create, """
                move-object/from16 v$key, p0
                iget-boolean v$currency, v$key, $KEY->p:Z
                iget-object v$key, v$key, $KEY->u:Ljava/lang/String;
                iget-object v$built, v$builder, $BUILDER->o:Ljava/util/List;
                invoke-static {v$key, v$currency, v$built}, $HINTS->popups(Ljava/lang/String;ZLjava/util/List;)Ljava/util/List;
                move-result-object v$popups
                iput-object v$popups, v$builder, $BUILDER->o:Ljava/util/List;
                iget-object v$hint, v$builder, $BUILDER->a:Ljava/lang/String;
                invoke-static {v$key, v$currency, v$hint, v$popups, v$built}, $HINTS->hint(Ljava/lang/String;ZLjava/lang/String;Ljava/util/List;Ljava/util/List;)Ljava/lang/String;
                move-result-object v$hint
                iput-object v$hint, v$builder, $BUILDER->a:Ljava/lang/String;
            """)
        }

        // 2. A changed option applies at once: our settings key counts as a keyboard setting, and the
        //    keyboards built before it are dropped.
        keyboardSettingsListenerFingerprint.method.addInstructions(0, """
            invoke-static {p2}, $HINTS->preferenceKey(Ljava/lang/String;)Ljava/lang/String;
            move-result-object p2
        """)
        keyboardCacheFingerprint.method.apply {
            val list = instructions.toList()
            val read = list.indexOfFirst {
                it.opcode == Opcode.IGET_OBJECT && ((it as ReferenceInstruction).reference as FieldReference)
                    .let { f -> f.definingClass == "Lk50/c;" && f.type == "Lk50/b;" }
            }
            if (read < 0) throw PatchException("keyboard cache not found")
            val map = (list[read] as OneRegisterInstruction).registerA
            addInstructions(read + 1, """
                invoke-static {v$map}, $HINTS->forgetKeyboards(Ljava/lang/Object;)V
            """)
        }

        // 3. SwiftKey's "Long-press symbols" setting decides for every layout: some layouts, such as
        //    Vietnamese, always showed the small characters, so turning the setting off did nothing there.
        hideHintsFingerprint.method.apply {
            val list = instructions.toList()
            val read = list.indexOfFirst {
                it.opcode == Opcode.IGET_BOOLEAN && ((it as ReferenceInstruction).reference as FieldReference)
                    .let { f -> f.definingClass == "Lhj0/c;" && f.name == "j" }
            }
            if (read < 0) throw PatchException("layout top text flag not found")
            val flag = (list[read] as OneRegisterInstruction).registerA
            addInstructions(read + 1, "const/4 v$flag, 0x0")
        }

        // 4. Currency of the layout's language: replace the phone's locale given to the key builder.
        buildKeyboardFingerprint.method.apply {
            val list = instructions.toList()
            val call = list.indexOfFirst {
                it.opcode == Opcode.INVOKE_STATIC && ((it as ReferenceInstruction).reference as MethodReference).isKeyBuilder()
            }
            if (call < 0) throw PatchException("key builder call not found")
            val args = list[call] as FiveRegisterInstruction
            val localeRegister = args.registerE
            val supplierRegister = args.registerF
            val phoneLocale = (call - 1 downTo 0).first {
                it.let { i -> list[i].opcode == Opcode.INVOKE_STATIC &&
                    ((list[i] as ReferenceInstruction).reference as MethodReference).let { m ->
                        m.definingClass == "Ll50/h;" && m.name == "c" } }
            }
            val result = list[phoneLocale + 1] as OneRegisterInstruction
            if (list[phoneLocale + 1].opcode != Opcode.MOVE_RESULT_OBJECT || result.registerA != localeRegister) {
                throw PatchException("phone locale register changed")
            }
            // The supplier register is written right after, so it is free here.
            if ((list[call - 1] as? OneRegisterInstruction)?.registerA != supplierRegister) {
                throw PatchException("supplier register changed")
            }
            // p7 is the layout (xj0.a); method b is not static, so p0 is this.
            addInstructions(phoneLocale + 2, """
                move-object/from16 v$supplierRegister, p7
                invoke-static {v$localeRegister, v$supplierRegister}, $HINTS->currencyLocale(Ljava/util/Locale;Ljava/lang/Object;)Ljava/util/Locale;
                move-result-object v$localeRegister
            """)
        }
    }
}
