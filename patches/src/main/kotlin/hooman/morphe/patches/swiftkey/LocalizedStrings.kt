package hooman.morphe.patches.swiftkey

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.ResourcePatchContext
import org.w3c.dom.Element

/**
 * Adds the patches' own strings: English as the default and Vietnamese in values-vi, so Android shows
 * them in the app's language. Each value is english to vietnamese.
 */
internal fun ResourcePatchContext.addLocalizedStrings(strings: Map<String, Pair<String, String>>) {
    for ((path, pick) in listOf<Pair<String, (Pair<String, String>) -> String>>(
        "res/values/strings.xml" to { it.first },
        "res/values-vi/strings.xml" to { it.second },
    )) {
        document(path).use { doc ->
            val root = doc.documentElement
            for ((name, value) in strings) {
                if ((0 until root.childNodes.length).any {
                        (root.childNodes.item(it) as? Element)?.getAttribute("name") == name
                    }) throw PatchException("String already patched: $name")
                root.appendChild(doc.createElement("string").apply {
                    setAttribute("name", name)
                    textContent = "\"" + pick(value).replace("\"", "\\\"").replace("'", "\\'") + "\""
                })
            }
        }
    }
}

