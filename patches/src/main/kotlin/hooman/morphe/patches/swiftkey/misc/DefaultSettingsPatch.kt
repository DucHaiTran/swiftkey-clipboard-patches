package hooman.morphe.patches.swiftkey.misc

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.removeInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import hooman.morphe.patches.swiftkey.swiftKeyCompatibility
import java.util.Base64

private const val SETTINGS = "Lapp/morphe/extension/swiftkey/DefaultSettings;"
private const val EXPORT_RECEIVER = "app.morphe.extension.swiftkey.SettingsExportReceiver"

/** Written by scripts/export-settings.py from a phone's current settings. */
private const val SETTINGS_FILE = "settings/default_settings.json"

private val applicationAttach = Fingerprint(
    definingClass = "Lcom/touchtype/SwiftKeyApplication;", name = "attachBaseContext", returnType = "V",
    parameters = listOf("Landroid/content/Context;"),
)

private val defaultSettingsResources = resourcePatch {
    compatibleWith(swiftKeyCompatibility)
    execute {
        document("AndroidManifest.xml").use { doc ->
            val apps = doc.getElementsByTagName("application")
            if (apps.length != 1) throw PatchException("Expected one SwiftKey application")
            apps.item(0).appendChild(doc.createElement("receiver").apply {
                setAttribute("android:name", EXPORT_RECEIVER)
                setAttribute("android:exported", "true")
                setAttribute("android:permission", "android.permission.DUMP")
            })
        }
    }
}

@Suppress("unused")
val defaultSettingsPatch = bytecodePatch(
    name = "Default settings",
    description = "Starts SwiftKey on a new device with the keyboard settings saved in this patch project " +
        "(toolbar, layout, theme, typing, sound, voice). Settings already changed on the device are kept.",
    default = false,
) {
    compatibleWith(swiftKeyCompatibility)
    dependsOn(defaultSettingsResources)
    extendWith("extensions/swiftkey.mpe")

    execute {
        val settings = object {}.javaClass.classLoader.getResourceAsStream(SETTINGS_FILE)?.use { it.readBytes() }
            ?: throw PatchException("$SETTINGS_FILE is missing: run scripts/export-settings.py")
        val encoded = Base64.getEncoder().encodeToString(settings)
        if (encoded.length > 60_000) throw PatchException("$SETTINGS_FILE is too large")

        mutableClassDefBy(SETTINGS).methods.single { it.name == "bundled" }.apply {
            removeInstructions(0, instructions.count())
            addInstructions(0, "const-string v0, \"$encoded\"\nreturn-object v0")
        }
        applicationAttach.method.apply {
            val end = instructions.toList().indexOfLast { it.opcode == Opcode.RETURN_VOID }
            if (end < 0) throw PatchException("SwiftKeyApplication.attachBaseContext changed")
            addInstructions(end, "invoke-static {p0}, $SETTINGS->apply(Landroid/content/Context;)V")
        }
    }
}
