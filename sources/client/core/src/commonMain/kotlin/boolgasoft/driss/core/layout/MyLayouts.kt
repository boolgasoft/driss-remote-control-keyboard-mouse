package boolgasoft.driss.core.layout

/** Where a setting is kept: SharedPreferences on Android. */
interface SettingStore {
    fun getString(key: String, fallback: String): String

    fun putString(key: String, value: String)
}

/**
 * "My layouts": the layouts the user knows, in their order of preference. One list
 * for every connection. When the remote computer changes input language, the phone looks
 * here first: the first one the server can type is taken -- back to latin, that is the
 * usual layout.
 *
 * At first, the layout of the device's language ([defaultLayout], asked only then). A layout
 * is added when the user accepts it from the banner, or picks it from the whole catalog.
 */
class MyLayouts(private val store: SettingStore, private val defaultLayout: () -> String) {

    /** The list, never empty. */
    fun get(): MutableList<String> {
        val lIds = ArrayList<String>()
        for (lId in store.getString(PREF, "").split(",")) {
            if (lId.isNotEmpty() && !lIds.contains(lId)) {
                lIds.add(lId)
            }
        }
        if (lIds.isEmpty()) {
            lIds.add(defaultLayout())
        }
        return lIds
    }

    /** Adds a layout at the end, if it is not there yet. */
    fun add(id: String) {
        val lIds = get()
        if (!lIds.contains(id)) {
            lIds.add(id)
            save(lIds)
        }
    }

    /** Removes a layout; the last one stays, the list is never empty. */
    fun remove(id: String) {
        val lIds = get()
        if (lIds.size > 1 && lIds.remove(id)) {
            save(lIds)
        }
    }

    /** Moves a layout one place up. */
    fun moveUp(id: String) {
        val lIds = get()
        val lIdx = lIds.indexOf(id)
        if (lIdx > 0) {
            lIds.removeAt(lIdx)
            lIds.add(lIdx - 1, id)
            save(lIds)
        }
    }

    /** Moves a layout one place down. */
    fun moveDown(id: String) {
        val lIds = get()
        val lIdx = lIds.indexOf(id)
        if (lIdx >= 0 && lIdx < lIds.size - 1) {
            lIds.removeAt(lIdx)
            lIds.add(lIdx + 1, id)
            save(lIds)
        }
    }

    /** Combining marks are shown on a dotted circle, unless the user unchecked it for this layout. */
    fun hasDottedCircle(id: String): Boolean = id !in withoutCircle()

    /** Kept when the layout leaves the list: it comes back as it was. */
    fun setDottedCircle(id: String, shown: Boolean) {
        val lIds = withoutCircle() - id
        store.putString(PREF_NO_CIRCLE, (if (shown) lIds else lIds + id).joinToString(","))
    }

    private fun withoutCircle(): List<String> =
        store.getString(PREF_NO_CIRCLE, "").split(",").filter { it.isNotEmpty() }

    private fun save(ids: List<String>) {
        store.putString(PREF, ids.joinToString(","))
    }

    companion object {
        /** Setting: the layout ids, in order, separated by commas. */
        const val PREF = "my_layouts"

        /** Setting: the ids of the layouts whose marks are shown without their dotted circle. */
        const val PREF_NO_CIRCLE = "layouts_without_dotted_circle"
    }
}
