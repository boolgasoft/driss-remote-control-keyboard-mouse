package boolgasoft.driss.core.layout

import boolgasoft.funcboard.JvmLanguageNames
import boolgasoft.funcboard.KeyboardDef
import boolgasoft.funcboard.KeyboardLoader
import boolgasoft.funcboard.LayoutCatalog
import kotlinx.coroutines.runBlocking
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * "Follow the remote computer" and "my layouts", as scenarios written from the
 * Java code they came from (ControlActivity and MyLayouts, client 1.10.6.6), on the real
 * layouts.
 */
class LayoutAdviceTest {

    private val mPlain = HashMap<String, KeyboardDef>()
    private val mLoader = LayoutCoverage.Loader { lId ->
        mPlain.getOrPut(lId) {
            KeyboardLoader.parse(PublishedLayouts.read("$lId.json"), lId, emptySet())
        }
    }

    @Suppress("DEPRECATION") // Locale(String): the constructor Android has
    private val mCatalog = LayoutCatalog.parse(PublishedLayouts.read("layouts-index.json"),
        JvmLanguageNames(Locale("fr")))

    /** A server typing every character of a layout, at the keys of its letters. */
    private suspend fun server(id: String): Pair<Set<Int>, Map<Int, Int>> {
        val lPlaces = LayoutCoverage.placesOf(mLoader, id)
        val lKeys = HashMap<Int, Int>()
        for (lIdx in lPlaces[0].indices) {
            lKeys[lPlaces[0][lIdx]] = lPlaces[1][lIdx]
        }
        return LayoutCoverage.charactersOf(mLoader, id)[1].toHashSet() to lKeys
    }

    private suspend fun coverage(layout: String, server: String, mine: List<String>): LayoutAdvice.Coverage {
        val (lCharset, lKeys) = server(server)
        return LayoutAdvice.coverage(mCatalog, mLoader, { "layout-azerty-fr" }, layout, lCharset, lKeys, mine)
    }

    @Test
    fun precheck() {
        assertSame(LayoutAdvice.Advice.Hidden, LayoutAdvice.precheck(null, "layout-azerty-fr", false))
        assertSame(LayoutAdvice.Advice.Hidden, LayoutAdvice.precheck(setOf(97), null, false))
        assertSame(LayoutAdvice.Advice.Hidden, LayoutAdvice.precheck(setOf(97), "layout-azerty-fr", true))
        assertSame(LayoutAdvice.Advice.NoMap, LayoutAdvice.precheck(emptySet(), "layout-azerty-fr", false))
        assertNull(LayoutAdvice.precheck(setOf(97), "layout-azerty-fr", false))
    }

    @Test
    fun aTypableLayoutShowsNothing() = runBlocking<Unit> {
        val lCoverage = coverage("layout-azerty-fr", "layout-azerty-fr", listOf())
        assertNull(lCoverage.best, "not computed above WARN_BELOW")
        assertEquals("Français — AZERTY", lCoverage.current.label)
        assertSame(LayoutAdvice.Advice.Hidden, LayoutAdvice.decide(lCoverage, true, false))
        assertSame(LayoutAdvice.Advice.Hidden, LayoutAdvice.decide(lCoverage, false, false))
    }

    @Test
    fun theRemoteComputerChangedScript() = runBlocking<Unit> {
        // AZERTY on the phone, Arabic on the remote computer, Arabic among my layouts
        val lCoverage = coverage("layout-azerty-fr", "layout-arabic-ar",
            listOf("layout-azerty-fr", "layout-arabic-ar"))
        val lBest = lCoverage.best!!
        assertEquals("layout-arabic-ar", lBest.id)
        assertEquals(true, lBest.mine)
        // with "follow": switch without asking, even with the banner closed
        val lSwitch = LayoutAdvice.decide(lCoverage, true, true)
        assertIs<LayoutAdvice.Advice.Switch>(lSwitch)
        assertEquals("layout-arabic-ar", lSwitch.id)
        // without: suggest it, unless the banner was closed
        val lSuggest = LayoutAdvice.decide(lCoverage, false, false)
        assertIs<LayoutAdvice.Advice.Suggest>(lSuggest)
        assertEquals("layout-arabic-ar", lSuggest.best.id)
        assertSame(LayoutAdvice.Advice.Hidden, LayoutAdvice.decide(lCoverage, false, true))
    }

    @Test
    fun aLayoutFromTheCatalogIsOnlySuggested() = runBlocking<Unit> {
        val lCoverage = coverage("layout-azerty-fr", "layout-arabic-ar", listOf("layout-azerty-fr"))
        val lBest = lCoverage.best!!
        assertEquals(false, lBest.mine)
        assertIs<LayoutAdvice.Advice.Suggest>(LayoutAdvice.decide(lCoverage, true, false))
    }

    @Test
    fun nothingBetterToSuggest() = runBlocking<Unit> {
        // a server with no letter of any layout: only digits
        val lCharset = ('0'.code..'9'.code).toHashSet()
        val lCoverage = LayoutAdvice.coverage(mCatalog, mLoader, { "layout-azerty-fr" },
            "layout-azerty-fr", lCharset, emptyMap(), listOf())
        assertNull(lCoverage.best)
        val lAdvice = LayoutAdvice.decide(lCoverage, true, false)
        assertIs<LayoutAdvice.Advice.Unsupported>(lAdvice)
        assertEquals("layout-azerty-fr", lAdvice.current.id)
    }

    @Test
    fun anUnknownLayoutKeepsItsIdAsLabel() = runBlocking<Unit> {
        // a layout no longer in the catalog: its id stands for its label
        val lCoverage = LayoutAdvice.coverage(listOf(), mLoader, { "layout-azerty-fr" },
            "layout-azerty-fr", setOf('a'.code), emptyMap(), listOf())
        assertEquals("layout-azerty-fr", lCoverage.current.label)
    }

    /** SharedPreferences as a map. */
    private class MapStore : SettingStore {
        val values = HashMap<String, String>()
        override fun getString(key: String, fallback: String): String = values[key] ?: fallback
        override fun putString(key: String, value: String) {
            values[key] = value
        }
    }

    @Test
    fun theDottedCircleIsKeptByLayout() {
        val lMine = MyLayouts(MapStore()) { "layout-azerty-fr" }
        lMine.add("layout-thai-th")
        assertEquals(true, lMine.hasDottedCircle("layout-thai-th"))
        lMine.setDottedCircle("layout-thai-th", false)
        lMine.setDottedCircle("layout-thai-th", false)
        lMine.setDottedCircle("layout-hindi-hi", false)
        lMine.setDottedCircle("layout-hindi-hi", true)
        // out of the list and back, it is as it was
        lMine.remove("layout-thai-th")
        lMine.add("layout-thai-th")
        assertEquals(false, lMine.hasDottedCircle("layout-thai-th"))
        assertEquals(true, lMine.hasDottedCircle("layout-hindi-hi"))
        assertEquals(listOf("layout-azerty-fr", "layout-thai-th"), lMine.get())
    }

    @Test
    fun myLayouts() {
        val lStore = MapStore()
        var lAsked = 0
        val lMine = MyLayouts(lStore) { lAsked++; "layout-azerty-fr" }
        assertEquals(listOf("layout-azerty-fr"), lMine.get())
        assertEquals(1, lAsked)
        lMine.add("layout-arabic-ar")
        lMine.add("layout-arabic-ar")
        assertEquals("layout-azerty-fr,layout-arabic-ar", lStore.values[MyLayouts.PREF])
        lMine.moveUp("layout-arabic-ar")
        assertEquals(listOf("layout-arabic-ar", "layout-azerty-fr"), lMine.get())
        lMine.moveUp("layout-arabic-ar")
        assertEquals(listOf("layout-arabic-ar", "layout-azerty-fr"), lMine.get())
        lMine.moveDown("layout-arabic-ar")
        assertEquals(listOf("layout-azerty-fr", "layout-arabic-ar"), lMine.get())
        lMine.moveDown("layout-arabic-ar")
        assertEquals(listOf("layout-azerty-fr", "layout-arabic-ar"), lMine.get())
        lMine.remove("layout-arabic-ar")
        lMine.remove("layout-azerty-fr")
        assertEquals(listOf("layout-azerty-fr"), lMine.get(), "the last one stays")
        // a list written badly: empty ids and doubles are dropped
        lStore.values[MyLayouts.PREF] = ",layout-greek-el,,layout-greek-el,layout-azerty-fr,"
        assertEquals(listOf("layout-greek-el", "layout-azerty-fr"), lMine.get())
    }
}
