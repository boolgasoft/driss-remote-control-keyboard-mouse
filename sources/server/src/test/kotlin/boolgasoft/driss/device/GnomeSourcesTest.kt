package boolgasoft.driss.device

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GnomeSourcesTest {

    private fun active(sources: String?, mru: String?) = GnomeSources.active(sources, mru)?.let { "${it.type}:${it.name}" }

    private fun system(localectl: String, file: String) =
        GnomeSources.system(localectl.lines(), file.lines())?.name

    @Test
    fun lastUsedAmongTheSources() {
        assertEquals("xkb:us", active("[('xkb', 'fr+oss'), ('xkb', 'us')]", "[('xkb', 'us'), ('xkb', 'fr+oss')]"))
        assertEquals("ibus:hangul", active("[('xkb', 'fr'), ('ibus', 'hangul')]", "[('ibus', 'hangul'), ('xkb', 'fr')]"))
    }

    @Test
    fun neverSwitched() {
        assertEquals("xkb:fr+oss", active("[('xkb', 'fr+oss'), ('xkb', 'us')]", "@a(ss) []"))
    }

    @Test
    fun usedSourceRemovedSince() {
        assertEquals("xkb:fr", active("[('xkb', 'fr')]", "[('xkb', 'us')]"))
        assertEquals("xkb:fr", active("[('xkb', 'de'), ('xkb', 'fr')]", "[('xkb', 'us'), ('xkb', 'fr')]"))
    }

    @Test
    fun noSource() {
        assertNull(active("@a(ss) []", "@a(ss) []"))
        assertNull(active("@a(ss) []", "[('xkb', 'us')]"))
        assertNull(active(null, null))
    }

    @Test
    fun sourcesNotReadable() {
        assertEquals("xkb:fr", active(null, "[('xkb', 'fr')]"))
        assertEquals("xkb:fr", active("No such key “sources”", "[('xkb', 'fr')]"))
    }

    @Test
    fun systemLayout() {
        val lFile = "# KEYBOARD CONFIGURATION FILE\n\nXKBMODEL=\"pc105\"\nXKBLAYOUT=\"fr\"\nXKBVARIANT=\"latin9\"\nXKBOPTIONS=\"\""
        assertEquals("de", system("System Locale: LANG=fr_FR.UTF-8\n    VC Keymap: de\n   X11 Layout: de\n    X11 Model: pc105", lFile))
        assertEquals("fr+oss", system("   X11 Layout: fr,us\n  X11 Variant: oss,", lFile))
        assertEquals("us", system("   X11 Layout: us,fr\n  X11 Variant: ,oss", lFile))
        assertEquals("fr+latin9", system("   X11 Layout: (unset)", lFile))
        assertEquals("fr+latin9", system("   X11 Layout: n/a", lFile))
        assertEquals("fr", system("", "XKBLAYOUT=fr"))
        assertNull(system("", "XKBLAYOUT=\"\""))
    }
}
