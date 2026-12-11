package hooman.morphe.patches.swiftkey.misc

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.patch.stringOption
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import hooman.morphe.patches.swiftkey.addLocalizedStrings
import hooman.morphe.patches.swiftkey.swiftKeyCompatibility
import org.w3c.dom.Document
import org.w3c.dom.Element

private const val STOCK_PACKAGE = "com.touchtype.swiftkey"
private val CONST_STRING = setOf(Opcode.CONST_STRING, Opcode.CONST_STRING_JUMBO)
private const val GET_IDENTIFIER =
    "Landroid/content/res/Resources;->getIdentifier(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)I"

private fun Document.elements(tag: String): List<Element> =
    getElementsByTagName(tag).let { list -> (0 until list.length).map { list.item(it) as Element } }

private var target = ""
private var label = ""

private fun Any.literal(): String? =
    if (this is ReferenceInstruction && opcode in CONST_STRING) (reference as StringReference).string else null

/** The package and its process names in code. Other apps' packages (".beta", ".cesar") stay. */
private fun renamed(value: String): String? = when {
    value == STOCK_PACKAGE -> target
    value == "$STOCK_PACKAGE/." -> "$target/."
    value.startsWith("$STOCK_PACKAGE:") && !value.contains("/") -> target + value.substring(STOCK_PACKAGE.length)
    value.startsWith("$STOCK_PACKAGE.") && value.removePrefix("$STOCK_PACKAGE.") in setOf(
        "fileprovider", "androidx-startup", "firebaseinitprovider", "adjust-lifecycle-provider",
        "DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
    ) -> target + value.substring(STOCK_PACKAGE.length)
    else -> null
}

private val packageNameResources = resourcePatch(description = "Moves the manifest to the new package name.") {
    // After every other patch, so the settings entries they add follow the package too.
    finalize {
        document("AndroidManifest.xml").use { manifest ->
            val root = manifest.documentElement
            if (root.getAttribute("package") != STOCK_PACKAGE) throw PatchException("Not SwiftKey's manifest")
            root.setAttribute("package", target)
            fun under(value: String) = value == STOCK_PACKAGE || value.startsWith("$STOCK_PACKAGE.")
            fun moved(value: String) = target + value.substring(STOCK_PACKAGE.length)
            val own = manifest.elements("permission").map { it.getAttribute("android:name") }.filter(::under).toSet()
            for (element in manifest.elements("*")) {
                for (attribute in listOf("android:name", "android:permission", "android:readPermission",
                        "android:writePermission")) {
                    val value = element.getAttribute(attribute)
                    if (value in own && element.tagName in setOf("permission", "uses-permission") ||
                        attribute != "android:name" && value in own) element.setAttribute(attribute, moved(value))
                }
                if (element.getAttribute("android:process").startsWith("$STOCK_PACKAGE:")) {
                    element.setAttribute("android:process", moved(element.getAttribute("android:process")))
                }
            }
            val application = manifest.elements("application").single()
            var authorities = 0
            for (provider in manifest.elements("provider").filter { it.parentNode == application }) {
                val list = provider.getAttribute("android:authorities").split(';')
                provider.setAttribute("android:authorities", list.joinToString(";") {
                    if (under(it)) moved(it).also { authorities++ } else it
                })
            }
            if (authorities < 3 || own.isEmpty()) {
                throw PatchException("Package rename found $authorities authorities and ${own.size} permissions")
            }
        }
        // A visible name of its own, so the copy can be told apart from the official app.
        addLocalizedStrings(mapOf("morphe_app_name" to (label to label)))
        document("AndroidManifest.xml").use { manifest ->
            var labels = 0
            for (element in manifest.elements("*")) {
                val isApp = element.tagName == "application"
                val isKeyboard = element.tagName == "service" &&
                    element.getAttribute("android:name") == "com.touchtype.KeyboardService"
                if (isApp || isKeyboard || element.getAttribute("android:label") == "@string/app_name") {
                    element.setAttribute("android:label", "@string/morphe_app_name")
                    labels++
                }
            }
            if (labels < 2) throw PatchException("Found only $labels labels to rename")
        }
        document("res/xml/prefsx_home_screen.xml").use { doc ->
            for (intent in doc.elements("intent")) {
                if (intent.getAttribute("android:targetPackage") == STOCK_PACKAGE) {
                    intent.setAttribute("android:targetPackage", target)
                }
            }
        }
    }
}

@Suppress("unused")
val changePackageNamePatch = bytecodePatch(
    name = "Change package name",
    description = "Installs next to the official SwiftKey under its own package name and app name. Microsoft account " +
        "sign-in and cloud sync may not work in the renamed copy.",
    default = false,
) {
    compatibleWith(swiftKeyCompatibility)
    val packageName = stringOption(
        key = "packageName",
        default = "org.morphe.swiftkey",
        title = "Package name",
        description = "Must be a valid Android package name, different from com.touchtype.swiftkey.",
        required = true,
    ) {
        it != null && it != STOCK_PACKAGE && !it.startsWith("$STOCK_PACKAGE.") &&
            it.matches(Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$"))
    }
    val appName = stringOption(
        key = "appName",
        default = "Morphe SwiftKey",
        title = "App name",
        description = "The name shown in the launcher and the keyboard list.",
        required = true,
    ) { !it.isNullOrBlank() && it.length <= 40 }
    dependsOn(packageNameResources)

    execute {
        target = packageName.value!!
        label = appName.value!!.trim()
        val sites = mutableListOf<Pair<String, Method>>()
        classDefForEach { c ->
            if (c.type.startsWith("Lapp/morphe/")) return@classDefForEach
            for (m in c.methods) {
                if (m.implementation?.instructions?.any { it.literal()?.let(::renamed) != null } == true) {
                    sites += c.type to m
                }
            }
        }
        var rewritten = 0
        var kept = 0
        for ((type, method) in sites) {
            val mutable = mutableClassDefBy(type).methods.first {
                it.name == method.name && it.parameterTypes == method.parameterTypes && it.returnType == method.returnType
            }
            val instructions = mutable.implementation!!.instructions.toList()
            for (index in instructions.indices) {
                val instruction = instructions[index]
                val to = instruction.literal()?.let(::renamed) ?: continue
                // Resource lookups name the resource table's package, which keeps the stock name.
                val lookup = instructions.subList(index + 1, minOf(index + 8, instructions.size)).any {
                    ((it as? ReferenceInstruction)?.reference as? MethodReference)?.toString() == GET_IDENTIFIER
                }
                if (lookup) { kept++; continue }
                val op = if (instruction.opcode == Opcode.CONST_STRING_JUMBO) "const-string/jumbo" else "const-string"
                mutable.replaceInstruction(index, "$op v${(instruction as OneRegisterInstruction).registerA}, \"$to\"")
                rewritten++
            }
        }
        if (rewritten < 15) throw PatchException("Only $rewritten package literals found ($kept kept for resources)")
    }
}
