package boolgasoft.driss.ui

import boolgasoft.driss.App
import javax.swing.JButton
import javax.swing.JOptionPane
import javax.swing.SwingUtilities
import javax.swing.Timer

/**
 * A warning at startup, before any window of the server: a dialog of its own, laid out
 * right to left in Arabic (a dialog without a parent does not follow the language).
 */
object StartupWarning {

    /**
     * Shows the warning and waits until it is closed; from any thread. With [closeAfterMs],
     * it closes by itself after that time, the seconds left counted down on its button
     * ("OK (10)"), for a warning nobody may be there to read (a second server started with
     * the session).
     */
    @JvmStatic
    @JvmOverloads
    fun show(text: String, closeAfterMs: Int = 0) {
        val lShow = Runnable {
            if (closeAfterMs > 0) showCountdown(text, closeAfterMs) else showPlain(text)
        }
        if (SwingUtilities.isEventDispatchThread()) {
            lShow.run()
        } else {
            SwingUtilities.invokeAndWait(lShow)
        }
    }

    /**
     * A yes/no question at startup, before any window; true for yes. From any thread. On macOS,
     * the app is brought to the front first: an app of the menu bar is never active by itself.
     */
    @JvmStatic
    fun ask(text: String): Boolean {
        var lYes = false
        val lAsk = Runnable {
            if (java.awt.Desktop.isDesktopSupported() &&
                java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.APP_REQUEST_FOREGROUND)) {
                java.awt.Desktop.getDesktop().requestForeground(true)
            }
            val lPane = JOptionPane(text, JOptionPane.QUESTION_MESSAGE, JOptionPane.YES_NO_OPTION)
            val lDialog = ServerParams.dialogOf(null, lPane, App.getLongName())
            lDialog.isAlwaysOnTop = true
            lDialog.isVisible = true
            lDialog.dispose()
            lYes = lPane.value == JOptionPane.YES_OPTION
        }
        if (SwingUtilities.isEventDispatchThread()) {
            lAsk.run()
        } else {
            SwingUtilities.invokeAndWait(lAsk)
        }
        return lYes
    }

    private fun showPlain(text: String) {
        val lDialog = ServerParams.dialogOf(null, JOptionPane(text, JOptionPane.WARNING_MESSAGE),
            App.getLongName())
        lDialog.isAlwaysOnTop = true
        lDialog.isVisible = true
        lDialog.dispose()
    }

    private fun showCountdown(text: String, closeAfterMs: Int) {
        var lLeft = (closeAfterMs + 999) / 1000
        val lButton = JButton(Texts.format("option.okCountdown", lLeft))

        val lPane = JOptionPane(text, JOptionPane.WARNING_MESSAGE, JOptionPane.DEFAULT_OPTION,
            null, arrayOf<Any>(lButton), lButton)
        // the colours of the main window's dialogs, its buttons included
        val lDialog = ServerParams.dialogOf(null, lPane, App.getLongName())
        lDialog.isAlwaysOnTop = true
        // the width of the start, the widest text, once the button has its style: it does
        // not shrink from 10 to 9
        lButton.preferredSize = lButton.preferredSize
        lDialog.pack()
        lDialog.setLocationRelativeTo(null)
        lButton.addActionListener { lDialog.isVisible = false }

        val lTimer = Timer(1000) {
            lLeft--
            if (lLeft <= 0) {
                lDialog.isVisible = false
            } else {
                lButton.text = Texts.format("option.okCountdown", lLeft)
            }
        }
        lTimer.start()
        lDialog.isVisible = true
        lTimer.stop()
        lDialog.dispose()
    }
}
