package hooman.morphe.patches.swiftkey.toolbar

import hooman.morphe.patches.swiftkey.addLocalizedStrings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.removeInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.addFreeRegisters
import app.morphe.patcher.util.p0Register
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import hooman.morphe.patches.swiftkey.swiftKeyCompatibility
import org.w3c.dom.Element

private const val TOOLBAR = "Lcom/touchtype/keyboard/toolbar/Toolbar;"
private const val BRIDGE = "Lapp/morphe/extension/swiftkey/ToolbarBridge;"
private const val HOOKS = "Lapp/morphe/extension/swiftkey/ToolbarHooks;"
private const val ACTIVITY = "app.morphe.extension.swiftkey.ToolbarSettingsActivity"

private object ToolbarRenderFingerprint : Fingerprint(
    definingClass = TOOLBAR, name = "g", returnType = "V", parameters = listOf("I", "Ljava/lang/Object;")
)
private object ToolbarStateFingerprint : Fingerprint(
    name = "toString", returnType = "Ljava/lang/String;", parameters = emptyList(),
    strings = listOf("ToolbarItemState(dynamicToolbarItems=")
)
// The More menu's controller owns the click listener opening the stock six-slot editor.
private object ToolbarEditorEntryFingerprint : Fingerprint(
    definingClass = "Lrd0/p1;", name = "<init>", returnType = "V",
    strings = listOf("toolbarPanel"),
)

// Moves an item in SwiftKey's drag panel and stores the order.
private object ToolbarDragFingerprint : Fingerprint(
    definingClass = "Lbb0/m0;", returnType = "V", parameters = listOf("I", "I", "I"),
    strings = listOf("changed_ordering"),
)

private val customToolbarResources = resourcePatch {
    compatibleWith(swiftKeyCompatibility)
    execute {
        // The native home icons are white and are tinted only for known keys.
        // Give the new preference its own icon that resolves the current theme.
        get("res/drawable/clean_toolbar_icon.xml").apply { parentFile.mkdirs() }.writeText("""
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="24dp" android:height="24dp"
                android:viewportWidth="24" android:viewportHeight="24">
                <path android:fillColor="?android:attr/textColorPrimary"
                    android:pathData="M3,5L21,5L21,19L3,19ZM5,7L5,17L19,17L19,7ZM6,8L8,8L8,10L6,10ZM10,8L12,8L12,10L10,10ZM14,8L18,8L18,10L14,10ZM6,12L8,12L8,14L6,14ZM10,12L18,12L18,14L10,14Z"
                    android:fillType="evenOdd"/>
            </vector>
        """.trimIndent())
        // Icons of the edit shortcuts (ToolbarEditActions), white like SwiftKey's own toolbar icons.
        // Switch keyboard: GboardSamsung's icon, two opposite arrows over a keyboard, on a 960 grid.
        get("res/drawable/morphe_toolbar_switch_keyboard.xml").writeText("""
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="24dp" android:height="24dp"
                android:viewportWidth="960" android:viewportHeight="960">
                <path android:fillColor="#ffffffff" android:pathData="M140,400H820A60,60 0 0 1 880,460V780A60,60 0 0 1 820,840H140A60,60 0 0 1 80,780V460A60,60 0 0 1 140,400ZM150,470V770H810V470ZM210,510H270V560H210Z M330,510H390V560H330Z M450,510H510V560H450ZM570,510H630V560H570Z M690,510H750V560H690ZM210,590H270V640H210Z M330,590H390V640H330Z M450,590H510V640H450ZM570,590H630V640H570Z M690,590H750V640H690ZM330,680H630V730H330ZM200,130H690V180H200Z M680,70L790,155L680,240ZM270,250H760V300H270Z M280,190L280,360L170,275Z"/>
            </vector>
        """.trimIndent())
        // Delete word: Gboard's backspace outline with a bar inside, on Material's 960 grid (y from -960).
        get("res/drawable/morphe_toolbar_delete_word.xml").writeText("""
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="24dp" android:height="24dp"
                android:viewportWidth="960" android:viewportHeight="960">
                <group android:translateY="960">
                    <path android:fillColor="#ffffffff" android:pathData="M360,-160q-19,0 -36,-8.5T296,-192L80,-480l216,-288q11,-15 28,-23.5t36,-8.5h440q33,0 56.5,23.5T880,-720v480q0,33 -23.5,56.5T800,-160H360ZM180,-480l180,240h440v-480H360L180,-480ZM400,-440v-80h320v80H400Z"/>
                </group>
            </vector>
        """.trimIndent())
        // Cut, Copy and Paste, like Samsung's Gboard: scissors, a sheet with C and a clipboard
        // with P. Letters are strokes over Material's outlines.
        mapOf(
            "morphe_toolbar_copy" to ("M16,1H4c-1.1,0 -2,0.9 -2,2v14h2V3h12V1zM19,5H8c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h11c1.1,0 2,-0.9 2,-2V7c0,-1.1 -0.9,-2 -2,-2zM19,21H8V7h11v14z"
                to "M15.9,11.6A3.3,3.3 0 1 0 15.9,16.4"),
            "morphe_toolbar_paste" to ("M19,2h-4.18C14.4,0.84 13.3,0 12,0c-1.3,0 -2.4,0.84 -2.82,2H5c-1.1,0 -2,0.9 -2,2v16c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM12,2c0.55,0 1,0.45 1,1s-0.45,1 -1,1 -1,-0.45 -1,-1 0.45,-1 1,-1zM19,20H5V4h2v3h10V4h2v16z"
                to "M10.2,18.5V9.5H13.2A2.25,2.25 0 0 1 13.2,14H10.2"),
            "morphe_toolbar_cut" to ("M9.64,7.64c0.23,-0.5 0.36,-1.05 0.36,-1.64 0,-2.21 -1.79,-4 -4,-4S2,3.79 2,6s1.79,4 4,4c0.59,0 1.14,-0.13 1.64,-0.36L10,12l-2.36,2.36C7.14,14.13 6.59,14 6,14c-2.21,0 -4,1.79 -4,4s1.79,4 4,4 4,-1.79 4,-4c0,-0.59 -0.13,-1.14 -0.36,-1.64L12,14l7,7h3v-1L9.64,7.64zM6,8c-1.1,0 -2,-0.89 -2,-2s0.9,-2 2,-2 2,0.89 2,2 -0.9,2 -2,2zM6,20c-1.1,0 -2,-0.89 -2,-2s0.9,-2 2,-2 2,0.89 2,2 -0.9,2 -2,2zM12,12.5c-0.28,0 -0.5,-0.22 -0.5,-0.5s0.22,-0.5 0.5,-0.5 0.5,0.22 0.5,0.5 -0.22,0.5 -0.5,0.5zM19,3l-6,6 2,2 7,-7L22,3z"
                to ""),
        ).forEach { (name, paths) ->
            val (outline, letter) = paths
            val stroke = if (letter.isEmpty()) "" else
                "\n    <path android:strokeColor=\"#ffffffff\" android:strokeWidth=\"1.7\" android:strokeLineCap=\"round\" " +
                    "android:strokeLineJoin=\"round\" android:pathData=\"$letter\"/>"
            get("res/drawable/$name.xml").writeText(
                "<vector xmlns:android=\"http://schemas.android.com/apk/res/android\"\n" +
                    "    android:width=\"24dp\" android:height=\"24dp\" android:viewportWidth=\"24\" android:viewportHeight=\"24\">\n" +
                    "    <path android:fillColor=\"#ffffffff\" android:pathData=\"$outline\"/>$stroke\n</vector>"
            )
        }
        // Select all, like Samsung's Gboard: a thin frame with a small square handle at each corner, A inside.
        get("res/drawable/morphe_toolbar_select_all.xml").writeText("""
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="24dp" android:height="24dp"
                android:viewportWidth="24" android:viewportHeight="24">
                <path android:strokeColor="#ffffffff" android:strokeWidth="1.2"
                    android:pathData="M5.6,4H18.4M20,5.6V18.4M18.4,20H5.6M4,18.4V5.6"/>
                <path android:fillColor="#ffffffff"
                    android:pathData="M2.4,2.4h3.2v3.2h-3.2zM18.4,2.4h3.2v3.2h-3.2zM2.4,18.4h3.2v3.2h-3.2zM18.4,18.4h3.2v3.2h-3.2z"/>
                <path android:strokeColor="#ffffffff" android:strokeWidth="1.7" android:strokeLineCap="round"
                    android:strokeLineJoin="round" android:pathData="M9,16.2L12,7.8L15,16.2M10.1,13.2H13.9"/>
            </vector>
        """.trimIndent())
        // Cursor keys: one character (single chevron) or one word (double chevron) left and right.
        mapOf(
            "morphe_toolbar_char_left" to "M15.41,7.41L14,6l-6,6 6,6 1.41,-1.41L10.83,12z",
            "morphe_toolbar_char_right" to "M10,6L8.59,7.41 13.17,12l-4.58,4.59L10,18l6,-6z",
            "morphe_toolbar_word_left" to "M17.59,18L19,16.59 14.42,12 19,7.41 17.59,6l-6,6zM11,18l1.41,-1.41L7.83,12l4.58,-4.59L11,6l-6,6z",
            "morphe_toolbar_word_right" to "M6.41,6L5,7.41 9.58,12 5,16.59 6.41,18l6,-6zM13,6l-1.41,1.41L16.17,12l-4.58,4.59L13,18l6,-6z",
        ).forEach { (name, path) ->
            get("res/drawable/$name.xml").writeText("""
                <vector xmlns:android="http://schemas.android.com/apk/res/android"
                    android:width="24dp" android:height="24dp"
                    android:viewportWidth="24" android:viewportHeight="24">
                    <path android:fillColor="#ffffffff" android:pathData="$path"/>
                </vector>
            """.trimIndent())
        }
        mapOf(
            "morphe_toolbar_clear_all" to "M15,16h4v2h-4zM15,8h7v2h-7zM15,12h6v2h-6zM3,18c0,1.1 0.9,2 2,2h6c1.1,0 2,-0.9 2,-2L13,8L3,8v10zM14,5h-3l-1,-1L6,4L5,5L2,5v2h12z",
            "morphe_toolbar_undo" to "M12.5,8c-2.65,0 -5.05,0.99 -6.9,2.6L2,7v9h9l-3.62,-3.62c1.39,-1.16 3.16,-1.88 5.12,-1.88 3.54,0 6.55,2.31 7.6,5.5l2.37,-0.78C21.08,11.03 17.15,8 12.5,8z",
            "morphe_toolbar_redo" to "M18.4,10.6C16.55,8.99 14.15,8 11.5,8c-4.65,0 -8.58,3.03 -9.96,7.22L3.9,16c1.05,-3.19 4.05,-5.5 7.6,-5.5 1.95,0 3.73,0.72 5.12,1.88L13,16h9V7l-3.6,3.6z",
        ).forEach { (name, path) ->
            get("res/drawable/$name.xml").writeText("""
                <vector xmlns:android="http://schemas.android.com/apk/res/android"
                    android:width="24dp" android:height="24dp"
                    android:viewportWidth="24" android:viewportHeight="24">
                    <path android:fillColor="#ffffffff" android:pathData="$path"/>
                </vector>
            """.trimIndent())
        }
        addLocalizedStrings(mapOf(
            "clean_toolbar_title" to ("Customise toolbar" to "Tùy chỉnh thanh công cụ"),
            "clean_toolbar_summary" to ("Choose the toolbar shortcuts, how many and their order" to
                "Chọn lối tắt, số lượng và thứ tự trên thanh công cụ"),
        ))
        document("AndroidManifest.xml").use { doc ->
            val apps = doc.getElementsByTagName("application")
            if (apps.length != 1) throw PatchException("Expected one SwiftKey application")
            // The Switch keyboard shortcut lists the other keyboards; Android 11+ hides them without this.
            doc.documentElement.appendChild(doc.createElement("queries").apply {
                appendChild(doc.createElement("intent").apply {
                    appendChild(doc.createElement("action").apply {
                        setAttribute("android:name", "android.view.InputMethod")
                    })
                })
            })
            apps.item(0).appendChild(doc.createElement("activity").apply {
                setAttribute("android:name", ACTIVITY)
                setAttribute("android:exported", "false")
                setAttribute("android:label", "@string/clean_toolbar_title")
                setAttribute("android:theme", "@android:style/Theme.Material.NoActionBar")
                setAttribute("android:parentActivityName", "com.touchtype.materialsettingsx.NavigationActivity")
            })
        }
        document("res/xml/prefsx_home_screen.xml").use { doc ->
            val preference = doc.createElement("Preference").apply {
                setAttribute("android:key", "swiftkey_clean_toolbar_editor")
                setAttribute("android:title", "@string/clean_toolbar_title")
                setAttribute("android:summary", "@string/clean_toolbar_summary")
                setAttribute("android:icon", "@drawable/clean_toolbar_icon")
                setAttribute("android:persistent", "false")
                appendChild(doc.createElement("intent").apply {
                    setAttribute("android:targetPackage", "com.touchtype.swiftkey")
                    setAttribute("android:targetClass", ACTIVITY)
                })
            }
            val root = doc.documentElement
            val anchor = (0 until root.childNodes.length).mapNotNull { root.childNodes.item(it) as? Element }
                .singleOrNull { it.getAttribute("android:key") == "@string/pref_home_launch_layout_and_keys_prefs" }
                ?: throw PatchException("SwiftKey layout/settings preference changed")
            root.insertBefore(preference, anchor.nextSibling)
        }
    }
}

@Suppress("unused")
val customToolbarPatch = bytecodePatch(
    name = "Customise toolbar",
    description = "Adds a local toolbar editor to SwiftKey settings. Choose and reorder shortcuts; " +
        "the native Reorder items panel (hold and drag) changes the same order. Choose fewer or more shortcuts; " +
        "native layout distributes visible icons and More options remains available.",
) {
    compatibleWith(swiftKeyCompatibility)
    dependsOn(customToolbarResources)
    extendWith("extensions/swiftkey.mpe")
    execute {
        val entry = ToolbarEditorEntryFingerprint.method
        val clickSites = entry.instructions.withIndex().filter { (_, instruction) ->
            ((instruction as? ReferenceInstruction)?.reference as? MethodReference)?.toString() ==
                "Landroid/view/View;->setOnClickListener(Landroid/view/View\$OnClickListener;)V"
        }
        if (clickSites.size != 1) throw PatchException("SwiftKey: toolbar editor entry was not unique")
        val click = clickSites.single()
        val replacement = when (val instruction = click.value) {
            is FiveRegisterInstruction -> "invoke-static {v${instruction.registerC}, v${instruction.registerD}}, "
            is RegisterRangeInstruction -> "invoke-static/range {v${instruction.startRegister} .. v${instruction.startRegister + 1}}, "
            else -> throw PatchException("SwiftKey: unsupported editor click invocation")
        } + "$HOOKS->bindEditor(Landroid/view/View;Landroid/view/View\$OnClickListener;)V"
        entry.replaceInstruction(click.index, replacement)

        val state = ToolbarStateFingerprint.method.definingClass
        val stateClass = classDefBy(state)
        val expectedFields = mapOf("a" to "Ljava/util/List;", "b" to "Ljava/util/ArrayList;",
            "c" to "Ljava/util/List;", "d" to "I")
        if (!expectedFields.all { (name, type) -> stateClass.fields.count { it.name == name && it.type == type } == 1 })
            throw PatchException("SwiftKey toolbar state fields changed")
        val ctor = stateClass.methods.singleOrNull {
            it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) ==
                listOf("Ljava/util/List;", "Ljava/util/ArrayList;", "Ljava/util/List;", "I")
        } ?: throw PatchException("SwiftKey toolbar state constructor changed")
        val originalRender = ToolbarRenderFingerprint.method
        val getter = originalRender.instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference as? MethodReference
        }.singleOrNull { it.returnType == state && it.parameterTypes.isEmpty() }
            ?: throw PatchException("SwiftKey toolbar model getter was not unique")
        // Splits SwiftKey's ordered items into toolbar, fixed and More options items; true notifies the views.
        val model = getter.definingClass
        val compute = classDefBy(model).methods.singleOrNull {
            it.returnType == state && it.parameterTypes.map(CharSequence::toString) == listOf("Z")
        } ?: throw PatchException("SwiftKey toolbar model changed")
        val modelField = classDefBy(TOOLBAR).fields.singleOrNull { it.type == getter.definingClass }
            ?: throw PatchException("SwiftKey toolbar model field was not unique")
        val itemInterface = originalRender.instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference as? MethodReference
        }.map { it.definingClass }.distinct().mapNotNull { classDefByOrNull(it) }
            .singleOrNull { candidate ->
                listOf("getItemId" to "I", "g" to "Ljava/lang/String;", "d" to "I").all { (name, result) ->
                    candidate.methods.count { it.name == name && it.returnType == result && it.parameterTypes.isEmpty() } == 1
                }
            }?.type ?: throw PatchException("SwiftKey toolbar item interface was not unique")

        // The chosen shortcuts come first in SwiftKey's own list too, and their number is the toolbar's size.
        mutableClassDefBy(model).methods.single { it.name == compute.name && it.parameterTypes.size == 1 &&
            it.returnType == state }.apply {
            val list = instructions.toList()
            val clamp = list.withIndex().filter { (_, instruction) ->
                val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference
                instruction.opcode == Opcode.INVOKE_STATIC && reference?.returnType == "I" &&
                    reference.parameterTypes.map(CharSequence::toString) == listOf("I", "I", "I")
            }.singleOrNull() ?: throw PatchException("SwiftKey toolbar size changed")
            val size = list.take(clamp.index).last {
                ((it as? ReferenceInstruction)?.reference as? MethodReference)?.toString() == "Ljava/util/ArrayList;->size()I"
            } as FiveRegisterInstruction
            val count = (clamp.value as FiveRegisterInstruction).registerC
            addInstructions(clamp.index, """
                invoke-static {v${size.registerC}, v$count}, $HOOKS->arrange(Ljava/util/ArrayList;I)I
                move-result v$count
            """)
        }
        // Dropping an item in SwiftKey's panel saves the new order.
        ToolbarDragFingerprint.method.apply {
            val save = instructions.toList().withIndex().filter { (_, instruction) ->
                val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference
                reference?.returnType == "V" &&
                    reference.parameterTypes.map(CharSequence::toString) == listOf("Ljava/util/ArrayList;")
            }.singleOrNull() ?: throw PatchException("SwiftKey toolbar drag panel changed")
            val items = (save.value as FiveRegisterInstruction).registerD
            addInstructions(save.index, "invoke-static {v$items}, $HOOKS->reordered(Ljava/util/ArrayList;)V")
        }

        val bridge = mutableClassDefBy(BRIDGE)
        fun rewrite(name: String, body: String) {
            val method = bridge.methods.single { it.name == name }.addFreeRegisters(6).first
            method.removeInstructions(0, method.instructions.size)
            method.addInstructions(0, body)
        }
        for ((name, hostName, result) in listOf(Triple("itemId", "getItemId", "I"),
            Triple("caption", "g", "Ljava/lang/String;"), Triple("icon", "d", "I"))) {
            val objectResult = result.startsWith("L")
            rewrite(name, """
                check-cast p0, $itemInterface
                invoke-interface {p0}, $itemInterface->$hostName()$result
                move-result${if (objectResult) "-object" else ""} v0
                return${if (objectResult) "-object" else ""} v0
            """)
        }
        rewrite("transform", """
            check-cast p0, $state
            iget-object v0, p0, $state->a:Ljava/util/List;
            iget-object v1, p0, $state->b:Ljava/util/ArrayList;
            iget-object v2, p0, $state->c:Ljava/util/List;
            invoke-static {v0, v1, v2, p1}, $HOOKS->select(Ljava/util/List;Ljava/util/List;Ljava/util/List;Landroid/view/View;)Ljava/util/ArrayList;
            move-result-object v0
            new-instance v1, $state
            new-instance v2, Ljava/util/ArrayList;
            invoke-direct {v2}, Ljava/util/ArrayList;-><init>()V
            iget-object v3, p0, $state->c:Ljava/util/List;
            iget v4, p0, $state->d:I
            invoke-direct {v1, v0, v2, v3, v4}, $ctor
            return-object v1
        """)
        rewrite("refresh", """
            check-cast p0, $TOOLBAR
            iget-object v0, p0, $modelField
            const/4 v1, 0x1
            invoke-virtual {v0, v1}, $compute
            move-result-object v0
            const/4 v1, 0x0
            invoke-virtual {p0, v1, v0}, $TOOLBAR->g(ILjava/lang/Object;)V
            return-void
        """)

        val scratch = originalRender.implementation!!.registerCount
        // addFreeRegisters copies incoming parameters back to their original
        // absolute registers. A p0 alias can then overlap a copied parameter.
        val originalThis = originalRender.p0Register
        val render = originalRender.addFreeRegisters(2).first
        val index = render.instructions.indexOfFirst {
            ((it as? ReferenceInstruction)?.reference as? MethodReference)?.toString() == getter.toString()
        }
        val result = render.instructions.getOrNull(index + 1)
        if (index < 0 || result?.opcode != Opcode.MOVE_RESULT_OBJECT)
            throw PatchException("SwiftKey toolbar getter result changed")
        val register = (result as OneRegisterInstruction).registerA
        render.addInstructions(index + 2, """
            move-object/from16 v$scratch, v$register
            move-object/from16 v${scratch + 1}, v$originalThis
            invoke-static/range {v$scratch .. v${scratch + 1}}, $BRIDGE->transform(Ljava/lang/Object;Landroid/view/View;)Ljava/lang/Object;
            move-result-object v$register
            check-cast v$register, $state
        """)

        // Once drawn: held shortcuts repeat, and the items may move into a scrolling row.
        val renderedField = classDefBy(TOOLBAR).fields.singleOrNull { it.type == "Ljava/util/List;" }
            ?: throw PatchException("SwiftKey toolbar item list field was not unique")
        val drawn = render.instructions.withIndex().filter { (_, instruction) ->
            instruction.opcode == Opcode.IPUT_OBJECT &&
                ((instruction as ReferenceInstruction).reference as? FieldReference)
                    ?.let { it.definingClass == TOOLBAR && it.name == renderedField.name } == true
        }.singleOrNull() ?: throw PatchException("SwiftKey toolbar render end changed")
        val stored = drawn.value as TwoRegisterInstruction
        render.addInstructions(drawn.index + 1, """
            move-object/from16 v$scratch, v${stored.registerB}
            move-object/from16 v${scratch + 1}, v${stored.registerA}
            invoke-static/range {v$scratch .. v${scratch + 1}}, $HOOKS->afterRender(Landroid/view/View;Ljava/util/List;)V
        """)
    }
}
