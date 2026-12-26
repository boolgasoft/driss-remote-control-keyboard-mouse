package boolgasoft.driss.device

/**
 * Which input source GNOME types with, from its settings (org.gnome.desktop.input-sources):
 * `sources`, the ones chosen, and `mru-sources`, the ones used, the last one first.
 *
 * `mru-sources` alone is not enough: empty until the layout is switched once, and it may keep
 * sources that were removed since. So, as GNOME does at login: the first of `mru-sources` still
 * among `sources`, else the first of `sources`. No source at all (the first-login questions not
 * answered): GNOME types with the system's layout.
 */
internal object GnomeSources {

    /** An input source: its [type] (xkb, ibus), its [name] (fr+oss, hangul), and which rule
     * chose it ([origin], for the log). */
    data class Source(val type: String, val name: String, val origin: String)

    private val SOURCE = Regex("""\('([^']*)', '([^']*)'\)""")

    /** The active source among the two settings, as gsettings prints them; null: none. */
    @JvmStatic
    fun active(sources: String?, mru: String?): Source? {
        val lUsed = parse(mru)
        if (!isList(sources)) {
            // "sources" not readable: what was used last, all there is
            return lUsed.firstOrNull()?.let { (lType, lName) -> Source(lType, lName, "last used") }
        }
        val lChosen = parse(sources)
        lUsed.firstOrNull { it in lChosen }?.let { (lType, lName) -> return Source(lType, lName, "last used") }
        return lChosen.firstOrNull()?.let { (lType, lName) -> Source(lType, lName, "first of the sources") }
    }

    /** gsettings printed a list, maybe empty (`@a(ss) []`), and not an error. */
    @JvmStatic
    fun isList(value: String?): Boolean = value != null && (value.startsWith("[") || value.startsWith("@a(ss)"))

    /**
     * The system's layout, from the output of `localectl status`, else from the lines of
     * /etc/default/keyboard (Debian, where localectl may not know it); null: in neither.
     */
    @JvmStatic
    fun system(localectl: List<String>, defaultKeyboard: List<String>): Source? =
        system(localectl, ':', "X11 Layout", "X11 Variant", "localectl")
            ?: system(defaultKeyboard, '=', "XKBLAYOUT", "XKBVARIANT", "/etc/default/keyboard")

    private fun system(lines: List<String>, separator: Char, layout: String, variant: String, from: String): Source? {
        // several layouts ("us,fr", variants ",oss"): the first one
        fun value(key: String): String = lines.map { it.trim() }
            .firstOrNull { it.substringBefore(separator).trim() == key }
            ?.substringAfter(separator, "")?.trim()?.trim('"', '\'')
            ?.takeUnless { it == "n/a" || it == "(unset)" }
            ?.substringBefore(',')?.trim().orEmpty()

        val lLayout = value(layout)
        if (lLayout.isEmpty()) {
            return null
        }
        val lVariant = value(variant)
        return Source("xkb", if (lVariant.isEmpty()) lLayout else "$lLayout+$lVariant", "no GNOME source, system layout of $from")
    }

    private fun parse(value: String?): List<Pair<String, String>> =
        SOURCE.findAll(value.orEmpty()).map { it.groupValues[1] to it.groupValues[2] }.toList()
}
