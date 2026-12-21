package boolgasoft.driss.ui.keyboard

import android.content.Context
import androidx.core.content.edit
import androidx.core.os.ConfigurationCompat
import boolgasoft.funcboard.JvmLanguageNames
import boolgasoft.funcboard.KeyboardDef
import boolgasoft.funcboard.KeyboardLoader
import boolgasoft.funcboard.LayoutCatalog
import boolgasoft.funcboard.compose.FuncboardLayouts
import boolgasoft.driss.App
import boolgasoft.driss.core.layout.LayoutCoverage
import boolgasoft.driss.core.layout.MyLayouts
import boolgasoft.driss.core.layout.SettingStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Runs [load]; a failure goes to [onFailure], but a cancellation is not one. */
inline fun <T> tryLoading(onFailure: (Exception) -> T, load: () -> T): T =
    try {
        load()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        onFailure(e)
    }

/**
 * The keyboard modules seen from Android: the layouts are those of the library,
 * the languages are those of the interface and of the device. What reads a file may be
 * called from the UI thread: the work is done off it.
 */
object AndroidLayouts {

    suspend fun load(name: String, settings: Set<String>?): KeyboardDef =
        withContext(Dispatchers.Default) { KeyboardLoader.load(FuncboardLayouts.source, name, settings) }

    /** Every layout, labelled and sorted in the language of the interface. */
    suspend fun catalog(context: Context): List<LayoutCatalog.Entry> {
        // the language of the interface, which may differ from the system's (chosen
        // in the settings); the context's configuration carries it, Locale.getDefault() not
        val lInterface = ConfigurationCompat.getLocales(context.resources.configuration)[0]!!
        return withContext(Dispatchers.Default) {
            LayoutCatalog.load(FuncboardLayouts.source, JvmLanguageNames(lInterface))
        }
    }

    /** The layout that follows the language of the device; FALLBACK if unreadable. */
    suspend fun resolveSystem(context: Context): String {
        val lEntries = tryLoading({ return LayoutCatalog.FALLBACK }) { catalog(context) }
        return deviceLayout(lEntries)
    }

    /** The layout of the device's language, among the entries; FALLBACK if none. */
    fun deviceLayout(entries: List<LayoutCatalog.Entry>): String {
        val lDevice = Locale.getDefault()
        return LayoutCatalog.resolveSystem(entries, lDevice.language, lDevice.country)
    }

    /** The layout of the interface's language, among the entries; FALLBACK if none. */
    fun interfaceLayout(context: Context, entries: List<LayoutCatalog.Entry>): String {
        val lInterface = ConfigurationCompat.getLocales(context.resources.configuration)[0]!!
        return LayoutCatalog.resolveSystem(entries, lInterface.language, lInterface.country)
    }

    /** "My layouts", kept in the app's preferences; at first, [defaultLayout]. */
    fun myLayouts(defaultLayout: String): MyLayouts =
        MyLayouts(object : SettingStore {
            override fun getString(key: String, fallback: String): String =
                App.getPreferences().getString(key, fallback) ?: fallback

            override fun putString(key: String, value: String) {
                App.getPreferences().edit { putString(key, value) }
            }
        }) { defaultLayout }

    /** The layouts as LayoutCoverage reads them: with no setting. */
    val coverageLoader = LayoutCoverage.Loader { id ->
        KeyboardLoader.load(FuncboardLayouts.source, id, KeyboardLoader.settingsOf())
    }
}
