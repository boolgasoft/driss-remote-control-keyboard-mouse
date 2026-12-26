package boolgasoft.driss.ui.settings

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import boolgasoft.funcboard.LayoutCatalog
import boolgasoft.driss.App
import boolgasoft.driss.R
import boolgasoft.driss.core.layout.MyLayouts
import boolgasoft.driss.ui.keyboard.AndroidLayouts
import boolgasoft.driss.ui.keyboard.tryLoading

/** A layout chosen in "My layouts" or in the whole catalog. */
fun interface OnLayoutChosen {
    fun onLayoutChosen(id: String)
}

/**
 * "My layouts": the same window from the settings and from the main window's
 * menu. A name chooses the layout; the arrows and the cross put the list in order;
 * "Others..." checks which ones are in it. When the layout shown leaves the list, the
 * first one takes its place. Under the layout shown, when it has combining marks (Thai,
 * Hindi...), a box shows or hides their dotted circle; under that one only, so that the box is not
 * taken for the choice of a layout.
 *
 * @param onDottedCircle that box was touched
 */
@Composable
fun MyLayoutsDialog(catalog: List<LayoutCatalog.Entry>, current: String?, onChoose: (String) -> Unit,
                    onDismiss: () -> Unit, onDottedCircle: () -> Unit = {}) {
    val lMine = remember { AndroidLayouts.myLayouts(AndroidLayouts.deviceLayout(catalog)) }
    var lIds by remember { mutableStateOf(lMine.get().toList()) }
    var lCatalogShown by remember { mutableStateOf(false) }
    var lShown by remember { mutableStateOf(current) }
    val lLabels = remember(catalog) { catalog.associate { it.id to (it.label ?: it.id) } }

    // a mark of the layout shown, on its circle, if it has some; read once the window is open
    var lMark by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(lShown) {
        lMark = null
        lMark = lShown?.let { lId ->
            tryLoading({ App.debug(it); null }) { AndroidLayouts.load(lId, null).circledMark() }
        }
    }

    /** Reads the list back; the layout shown left it: the first one takes its place. */
    fun reload() {
        lIds = lMine.get()
        if (lShown !in lIds) {
            lShown = lIds.first()
            onChoose(lIds.first())
        }
    }

    if (lCatalogShown) {
        CatalogDialog(catalog, lIds, onDone = { lChecked ->
            // the new ones join at the end, in the catalog's order, then the ones unchecked
            // leave: the other way round, the list would keep its last one (never empty)
            for (lId in lChecked) {
                lMine.add(lId)
            }
            for (lId in lIds) {
                if (lId !in lChecked) {
                    lMine.remove(lId)
                }
            }
            reload()
            lCatalogShown = false
        }, onCancel = { lCatalogShown = false })
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        // wider than a usual dialog: the name keeps some room beside its three buttons
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(stringResource(R.string.text_my_layouts)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                lIds.forEachIndexed { lIdx, lId ->
                    if (lIdx > 0) {
                        HorizontalDivider()
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // a check before the layout shown, in place of a radio button that
                        // would take the room of the name; the same room left empty before
                        // the others, so that the names stay aligned
                        Row(modifier = Modifier.weight(1f)
                                .clickable { onChoose(lId); onDismiss() }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(24.dp)) {
                                if (lId == lShown) {
                                    Icon(Icons.Filled.Check, null)
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(lLabels[lId] ?: lId)
                        }
                        IconButton(onClick = { lMine.moveUp(lId); lIds = lMine.get() },
                            enabled = lIdx > 0) {
                            Icon(Icons.Filled.KeyboardArrowUp, stringResource(R.string.text_move_up))
                        }
                        IconButton(onClick = { lMine.moveDown(lId); lIds = lMine.get() },
                            enabled = lIdx < lIds.size - 1) {
                            Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.text_move_down))
                        }
                        // the list is never empty
                        IconButton(onClick = { lMine.remove(lId); reload() },
                            enabled = lIds.size > 1) {
                            Icon(Icons.Filled.Close, stringResource(R.string.text_remove))
                        }
                    }
                    if (lId == lShown) {
                        lMark?.let { DottedCircleChoice(lMine, lId, it, onDottedCircle) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.text_ok)) }
        },
        dismissButton = {
            TextButton(onClick = { lCatalogShown = true }) {
                Text(stringResource(R.string.text_layout_others))
            }
        },
    )
}

/** Under the name of the layout shown: its combining marks on a dotted circle, or alone. */
@Composable
private fun DottedCircleChoice(mine: MyLayouts, id: String, mark: String, onChange: () -> Unit) {
    var lShown by remember(id) { mutableStateOf(mine.hasDottedCircle(id)) }
    Row(
        modifier = Modifier.fillMaxWidth()
            .toggleable(value = lShown, role = Role.Checkbox, onValueChange = {
                mine.setDottedCircle(id, it)
                lShown = it
                onChange()
            })
            // under the name, past the check of the layout shown
            .padding(start = 32.dp, top = 4.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = lShown, onCheckedChange = null)
        Spacer(modifier = Modifier.width(12.dp))
        Text(stringResource(R.string.text_dotted_circle, mark), style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * The whole catalog, sorted by label: the layouts checked are my layouts, several at once.
 * On top, as for the language of the interface, the layouts of the device's language and
 * of the interface's. OK gives the ones checked, in the catalog's order.
 */
@Composable
private fun CatalogDialog(catalog: List<LayoutCatalog.Entry>, mine: List<String>,
                          onDone: (List<String>) -> Unit, onCancel: () -> Unit) {
    var lChecked by remember { mutableStateOf(mine.toSet()) }
    val lContext = LocalContext.current
    val lSuggested = remember(catalog) {
        val lDevice = AndroidLayouts.deviceLayout(catalog)
        val lInterface = AndroidLayouts.interfaceLayout(lContext, catalog)
        // the same layout once, under the device's language
        listOf(lDevice to R.string.text_language_device, lInterface to R.string.text_interface_language)
            .distinctBy { it.first }
    }
    val lLabels = remember(catalog) { catalog.associate { it.id to (it.label ?: it.id) } }

    @Composable
    fun Choice(id: String, label: String, why: Int?) {
        val lIn = id in lChecked
        Row(
            modifier = Modifier.fillMaxWidth()
                // the last one stays checked: the list is never empty
                .toggleable(value = lIn, enabled = !lIn || lChecked.size > 1, onValueChange = {
                    lChecked = if (lIn) lChecked - id else lChecked + id
                })
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = lIn, onCheckedChange = null, enabled = !lIn || lChecked.size > 1)
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(label)
                if (why != null) {
                    Text(stringResource(why), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.text_keyboard_layout)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                for ((lId, lWhy) in lSuggested) {
                    Choice(lId, lLabels[lId] ?: lId, lWhy)
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                for (lEntry in catalog) {
                    Choice(lEntry.id, lEntry.label ?: lEntry.id, null)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDone(catalog.map { it.id }.filter { it in lChecked }) }) {
                Text(stringResource(R.string.text_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.text_cancel)) }
        },
    )
}

/** Shows "My layouts" over an activity drawn with views (the main window). */
object MyLayoutsWindow {

    @JvmStatic
    fun show(activity: ComponentActivity, catalog: List<LayoutCatalog.Entry>, current: String?,
             onDottedCircle: () -> Unit, onChosen: OnLayoutChosen) {
        val lRoot = activity.findViewById<ViewGroup>(android.R.id.content)
        val lView = ComposeView(activity)
        lView.setContent {
            DrissTheme {
                MyLayoutsDialog(catalog, current, onChoose = { onChosen.onLayoutChosen(it) },
                    // not while the click is being handled
                    onDismiss = { lRoot.post { lRoot.removeView(lView) } },
                    onDottedCircle = onDottedCircle)
            }
        }
        lRoot.addView(lView)
    }
}
