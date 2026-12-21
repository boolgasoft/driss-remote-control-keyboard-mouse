package boolgasoft.driss.ui

import boolgasoft.driss.pairing.PairingDisplay
import java.awt.Font
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JComponent
import javax.swing.JDialog
import javax.swing.JLabel
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.SwingUtilities
import javax.swing.Timer

/**
 * The pairing code, shown by itself when a new phone asks to pair: the computer often has no
 * keyboard nor mouse, nothing is to be clicked. Large, to be read from a sofa on a TV. Above all
 * windows, and gone once the code is no longer valid.
 *
 * The phone's name comes from the network: shown as plain text only (a Swing label starting with
 * <html> would be read as HTML).
 */
class PairingCodeDialog : PairingDisplay {

    private var mDialog: JDialog? = null
    private var mTimer: Timer? = null

    override fun showCode(phoneName: String, code: String) = onEventThread {
        val lCode = label(code.substring(0, 3) + " " + code.substring(3))
        lCode.font = lCode.font.deriveFont(Font.BOLD, lCode.font.size2D * 4)
        show(listOf(label(Texts.format("pairing.request", phoneName)), Box.createVerticalStrut(12),
            label(Texts.get("pairing.typeCode")), Box.createVerticalStrut(8), lCode, Box.createVerticalStrut(8),
            label(Texts.get("pairing.validity"))), 0)
    }

    override fun hideCode() = onEventThread { close() }

    override fun paired(phoneName: String) = onEventThread {
        show(listOf(label(Texts.format("pairing.paired", phoneName))), MESSAGE_MS)
    }

    override fun closedAfterFailures() = onEventThread {
        show(Texts.get("pairing.closed").split("\n").map { label(it) }, CLOSED_MS)
    }

    /** Replaces what is shown by [lines]; closes after [closeAfterMs] when not 0. */
    private fun show(lines: List<java.awt.Component>, closeAfterMs: Int) {
        close()
        val lPanel = JPanel()
        lPanel.layout = BoxLayout(lPanel, BoxLayout.Y_AXIS)
        lPanel.isOpaque = false
        for (lLine in lines) {
            (lLine as? JComponent)?.alignmentX = JComponent.CENTER_ALIGNMENT
            lPanel.add(lLine)
        }
        // no button: nobody may be there to click, it goes by itself
        val lPane = JOptionPane(lPanel, JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION, null, arrayOf<Any>())
        val lDialog = ServerParams.dialogOf(null, lPane, Texts.get("pairing.title"))
        lDialog.isModal = false
        lDialog.isAlwaysOnTop = true
        lDialog.defaultCloseOperation = JDialog.DISPOSE_ON_CLOSE
        lDialog.pack()
        lDialog.setLocationRelativeTo(null)
        lDialog.isVisible = true
        lDialog.toFront()
        mDialog = lDialog
        if (closeAfterMs > 0) {
            mTimer = Timer(closeAfterMs) { close() }.apply {
                isRepeats = false
                start()
            }
        }
    }

    private fun close() {
        mTimer?.stop()
        mTimer = null
        mDialog?.dispose()
        mDialog = null
    }

    private fun label(text: String): JLabel = JLabel(text).apply {
        putClientProperty("html.disable", true)
        font = font.deriveFont(font.size2D * 1.4f)
    }

    private fun onEventThread(action: () -> Unit) {
        if (SwingUtilities.isEventDispatchThread()) action() else SwingUtilities.invokeLater(action)
    }

    private companion object {
        const val MESSAGE_MS = 4_000
        const val CLOSED_MS = 30_000
    }
}
