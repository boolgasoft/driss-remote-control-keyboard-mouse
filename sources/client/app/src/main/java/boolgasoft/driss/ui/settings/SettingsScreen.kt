package boolgasoft.driss.ui.settings

import boolgasoft.driss.ui.activity.LicensesActivity
import boolgasoft.driss.release.AppUpdateAdvice
import boolgasoft.driss.update.AppInstaller
import boolgasoft.driss.update.AppUpdateCheck
import boolgasoft.driss.update.actOnUpdate
import boolgasoft.driss.update.openReleasePage
import boolgasoft.driss.update.updateAnywayText
import boolgasoft.driss.update.updateText
import android.content.Intent
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.os.LocaleListCompat
import boolgasoft.funcboard.LayoutCatalog
import boolgasoft.driss.App
import boolgasoft.driss.R
import boolgasoft.driss.ui.Skin
import boolgasoft.driss.ui.keyboard.AndroidLayouts
import boolgasoft.driss.ui.keyboard.tryLoading
import kotlinx.coroutines.launch

/** Left and right margin of every row, as the rows of the main screen. */
private val ROW_PADDING = 16.dp

/**
 * The settings screen, in Compose. Same settings, same keys as before; the
 * numbers are checked before their field closes.
 */
@Composable
fun SettingsScreen(preferences: SharedPreferences) {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Section(stringResource(R.string.text_language), first = true)
        LanguageRow()

        Section(stringResource(R.string.text_appearance))
        SkinRow(preferences)

        Section(stringResource(R.string.text_layouts))
        MyLayoutsRow()
        FlagRow(preferences, DrissSettings.FOLLOW_REMOTE)
        NumberRow(preferences, DrissSettings.KEYBOARD_HEIGHT)
        NumberRow(preferences, DrissSettings.KEYBOARD_LONG_PRESS_DELAY)
        NumberRow(preferences, DrissSettings.KEYBOARD_VIBRATION)

        Section(stringResource(R.string.text_pointer_and_wheel))
        for (lNumber in DrissSettings.POINTER_AND_WHEEL) {
            NumberRow(preferences, lNumber)
        }
        NumberRow(preferences, DrissSettings.TOUCHPAD_VIBRATION)

        Section(stringResource(R.string.text_options))
        for (lFlag in DrissSettings.OPTIONS) {
            FlagRow(preferences, lFlag)
        }

        Section(stringResource(R.string.text_about))
        // a proper name, not translated
        InfoRow(stringResource(R.string.app_name), stringResource(R.string.app_sub_name))
        // the numbers as text: Western digits in every language, as in the server's log
        InfoRow(stringResource(R.string.text_version), stringResource(R.string.text_version_summary,
            App.VERSION.toString(), App.VERSION.protocolMax.toString(),
            App.VERSION.protocolMin.toString(), App.VERSION.protocolMax.toString()))
        val lContext = LocalContext.current
        UpdateRow()
        SettingRow(stringResource(R.string.text_open_source_licenses),
            stringResource(R.string.text_open_source_licenses_summary), onClick = {
                lContext.startActivity(Intent(lContext, LicensesActivity::class.java))
            })
    }
}

/**
 * A newer version, even when its banner was closed. When servers should be updated first, the
 * app can be installed anyway, here only, after a confirmation.
 */
@Composable
private fun UpdateRow() {
    val lContext = LocalContext.current
    val lActivity = LocalActivity.current
    var lConfirming by remember { mutableStateOf(false) }
    // read again at each change: the download then the installation, a server just updated
    var lAdvice by remember { mutableStateOf(AppUpdateCheck.advice(App.connectionNames()), neverEqualPolicy()) }
    DisposableEffect(Unit) {
        val lListener: () -> Unit = {
            ContextCompat.getMainExecutor(lContext).execute { lAdvice = AppUpdateCheck.advice(App.connectionNames()) }
        }
        AppUpdateCheck.addListener(lListener)
        onDispose { AppUpdateCheck.removeListener(lListener) }
    }
    val lShown = lAdvice
    val lText = updateText(lContext, lShown) ?: return
    SettingRow(stringResource(R.string.text_update), lText, onClick = {
        if (lActivity != null && lShown is AppUpdateAdvice.ServersFirst && AppInstaller.canInstall(lShown.release)) {
            lConfirming = !AppInstaller.isBusy()
        } else {
            lActivity?.actOnUpdate(lShown) ?: lContext.openReleasePage(lShown)
        }
    })
    if (lConfirming && lActivity != null && lShown is AppUpdateAdvice.ServersFirst) {
        AlertDialog(
            onDismissRequest = { lConfirming = false },
            title = { Text(stringResource(R.string.text_update_anyway_title, lShown.release.tag)) },
            text = { Text(updateAnywayText(lContext, lShown)) },
            confirmButton = {
                TextButton(onClick = {
                    lConfirming = false
                    AppInstaller.install(lActivity, lShown.release)
                }) { Text(stringResource(R.string.text_update_anyway)) }
            },
            dismissButton = {
                TextButton(onClick = { lConfirming = false }) { Text(stringResource(R.string.text_cancel)) }
            },
        )
    }
}

@Composable
private fun Section(title: String, first: Boolean = false) {
    if (!first) {
        HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
    }
    // larger than the rows' titles, so that it reads as a heading
    Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = ROW_PADDING, end = ROW_PADDING, top = 16.dp, bottom = 4.dp))
}

/** A row with a title, maybe a summary, and something on the right. */
@Composable
private fun SettingRow(title: String, summary: String?, onClick: (() -> Unit)?,
                       trailing: @Composable (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = ROW_PADDING, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (summary != null) {
                Text(summary, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(16.dp))
            trailing()
        }
    }
}

@Composable
private fun InfoRow(title: String, summary: String) {
    SettingRow(title, summary, onClick = null)
}

/** The value is held as state, written to the preferences at each change. */
@Composable
private fun FlagRow(preferences: SharedPreferences, flag: DrissSettings.Flag) {
    var lChecked by remember { mutableStateOf(preferences.getBoolean(flag.key, flag.default)) }
    val lToggle = {
        lChecked = !lChecked
        preferences.edit { putBoolean(flag.key, lChecked) }
    }
    SettingRow(stringResource(flag.title), flag.summary?.let { stringResource(it) }, onClick = lToggle) {
        Checkbox(checked = lChecked, onCheckedChange = { lToggle() })
    }
}

/** The value is held as state, written to the preferences once checked. */
@Composable
private fun NumberRow(preferences: SharedPreferences, number: DrissSettings.Number) {
    var lEditing by remember { mutableStateOf(false) }
    var lValue by remember {
        mutableStateOf(preferences.getString(number.key, number.default) ?: number.default)
    }
    SettingRow(stringResource(number.title), number.summary?.let { stringResource(it) },
        onClick = { lEditing = true }) {
        Text(lValue, style = MaterialTheme.typography.bodyLarge)
    }
    if (lEditing) {
        NumberDialog(number, lValue, onDone = { lNew ->
            lValue = lNew
            preferences.edit { putString(number.key, lNew) }
            lEditing = false
        }, onCancel = { lEditing = false })
    }
}

/** A free field; OK keeps the value only once it is a number within the bounds. */
@Composable
private fun NumberDialog(number: DrissSettings.Number, value: String, onDone: (String) -> Unit,
                         onCancel: () -> Unit) {
    val lContext = LocalContext.current
    var lTyped by remember { mutableStateOf(value) }
    var lError by remember { mutableStateOf(false) }
    val lRange = stringResource(if (number.integer) R.string.text_integer_range else R.string.text_number_range,
        DrissSettings.format(number.min), DrissSettings.format(number.max(lContext))) +
        " " + stringResource(R.string.text_default_value, number.default)
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(number.title)) },
        text = {
            OutlinedTextField(
                value = lTyped,
                onValueChange = { lTyped = it; lError = false },
                singleLine = true,
                isError = lError,
                supportingText = { Text(lRange) },
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (number.integer) KeyboardType.Number else KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val lChecked = DrissSettings.check(number, lTyped, lContext)
                if (lChecked == null) {
                    lError = true
                } else {
                    onDone(lChecked)
                }
            }) { Text(stringResource(R.string.text_ok)) }
        },
        dismissButton = {
            Row {
                // fills the field only: OK still keeps it, Cancel still leaves the value
                TextButton(onClick = { lTyped = number.default; lError = false }) {
                    Text(stringResource(R.string.text_default))
                }
                TextButton(onClick = onCancel) { Text(stringResource(R.string.text_cancel)) }
            }
        },
    )
}

/**
 * The language of the interface: kept by AppCompat, not in the preferences -- the
 * same as the system's "App language" setting (Android 13 and later).
 */
@Composable
private fun LanguageRow() {
    var lChoosing by remember { mutableStateOf(false) }
    val lNames = stringArrayResource(R.array.language_names)
    val lCodes = stringArrayResource(R.array.language_codes)
    val lLocales = AppCompatDelegate.getApplicationLocales()
    val lCurrent = if (lLocales.isEmpty) "" else lLocales.get(0)?.language ?: ""
    val lIndex = lCodes.indexOf(lCurrent).coerceAtLeast(0)
    SettingRow(stringResource(R.string.text_interface_language), lNames[lIndex],
        onClick = { lChoosing = true })
    if (lChoosing) {
        ChoiceDialog(stringResource(R.string.text_interface_language), lNames.toList(), lIndex,
            onChoose = { lIdx ->
                lChoosing = false
                // recreates the activity in the new language
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lCodes[lIdx]))
            }, onDismiss = { lChoosing = false })
    }
}

/** The colours of the app: the screen is drawn again at once in the skin chosen. */
@Composable
private fun SkinRow(preferences: SharedPreferences) {
    var lChoosing by remember { mutableStateOf(false) }
    val lActivity = LocalActivity.current
    val lSkins = Skin.entries
    val lIndex = lSkins.indexOf(Skin.current(preferences))
    val lNames = lSkins.map { stringResource(it.title) }
    SettingRow(stringResource(R.string.text_skin), lNames[lIndex], onClick = { lChoosing = true })
    if (lChoosing) {
        ChoiceDialog(stringResource(R.string.text_skin), lNames, lIndex, onChoose = { lIdx ->
            lChoosing = false
            if (lIdx != lIndex) {
                preferences.edit { putString(Skin.PREFERENCE, lSkins[lIdx].key) }
                lActivity?.recreate()
            }
        }, onDismiss = { lChoosing = false })
    }
}

/** One choice among a few, each with its radio button; a tap chooses and closes. */
@Composable
private fun ChoiceDialog(title: String, names: List<String>, selected: Int, onChoose: (Int) -> Unit,
                         onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                names.forEachIndexed { lIdx, lName ->
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .selectable(selected = lIdx == selected, onClick = { onChoose(lIdx) })
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = lIdx == selected, onClick = null)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(lName)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.text_cancel)) }
        },
    )
}

/**
 * My layouts: the same window as from the main window's menu. A layout chosen
 * here is shown back in the main window.
 */
@Composable
private fun MyLayoutsRow() {
    val lContext = LocalContext.current
    val lResources = LocalResources.current
    val lScope = rememberCoroutineScope()
    var lCatalog by remember { mutableStateOf<List<LayoutCatalog.Entry>?>(null) }

    SettingRow(stringResource(R.string.text_my_layouts), stringResource(R.string.text_my_layouts_summary),
        onClick = {
            lScope.launch {
                lCatalog = tryLoading({
                    App.showToast(lResources.getString(R.string.text_layout_list_failed, it.message))
                    App.debug(it)
                    null
                }) { AndroidLayouts.catalog(lContext) }
            }
        })

    val lShown = lCatalog
    if (lShown != null) {
        MyLayoutsDialog(lShown, DrissSettings.currentLayout(lShown),
            onChoose = { DrissSettings.chooseLayout(lShown, it) },
            onDismiss = { lCatalog = null })
    }
}
