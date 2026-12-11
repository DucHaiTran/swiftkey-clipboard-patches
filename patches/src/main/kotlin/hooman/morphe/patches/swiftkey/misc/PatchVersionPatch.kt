package hooman.morphe.patches.swiftkey.misc

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.resourcePatch
import hooman.morphe.patches.swiftkey.addLocalizedStrings
import hooman.morphe.patches.swiftkey.swiftKeyCompatibility
import org.w3c.dom.Element

/** Written by the build from gradle.properties. */
private const val VERSION_FILE = "morphe/patches-version.txt"

@Suppress("unused")
val patchVersionPatch = resourcePatch(
    name = "Show patch version",
    description = "Adds the version of these patches below SwiftKey's own version in Settings > About.",
) {
    compatibleWith(swiftKeyCompatibility)
    execute {
        val version = object {}.javaClass.classLoader.getResourceAsStream(VERSION_FILE)?.use { String(it.readBytes()).trim() }
            ?: throw PatchException("$VERSION_FILE is missing")
        addLocalizedStrings(mapOf(
            "morphe_patches_version_title" to ("Morphe patches" to "Bản patch Morphe"),
            "morphe_patches_version_summary" to ("Version $version" to "Phiên bản $version"),
        ))
        document("res/xml/prefs_about_screen.xml").use { doc ->
            val root = doc.documentElement
            root.setAttribute("xmlns:app", "http://schemas.android.com/apk/res-auto")
            val swiftKeyVersion = (0 until root.childNodes.length).mapNotNull { root.childNodes.item(it) as? Element }
                .singleOrNull { it.getAttribute("android:key") == "@string/pref_about_version_key" }
                ?: throw PatchException("SwiftKey's About screen changed")
            root.insertBefore(doc.createElement("Preference").apply {
                setAttribute("android:key", "morphe_patches_version")
                setAttribute("android:title", "@string/morphe_patches_version_title")
                setAttribute("android:summary", "@string/morphe_patches_version_summary")
                setAttribute("android:persistent", "false")
                setAttribute("app:iconSpaceReserved", "false")
            }, swiftKeyVersion.nextSibling)
        }
    }
}
