package boolgasoft.driss.ui

import boolgasoft.driss.App
import boolgasoft.driss.pairing.PhoneList
import boolgasoft.driss.pairing.ServerSecurity
import boolgasoft.driss.security.Fingerprint
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JDialog
import javax.swing.JLabel
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JTable
import javax.swing.ListSelectionModel
import javax.swing.ScrollPaneConstants
import javax.swing.Timer
import javax.swing.table.AbstractTableModel

/**
 * The phones allowed to drive this computer, in a table: their name, when they last connected,
 * their key; a way to remove one, and a button that opens pairing for a new phone, as a paired
 * phone can.
 *
 * Read again every few seconds while shown: a phone pairs, another server (another account)
 * changes the common list. Names come from the network: plain text only (a label starting with
 * <html> would be read as HTML, the table's cells are labels too).
 */
class PhonesDialog private constructor(private val owner: Component?, private val security: ServerSecurity) {

    private val mModel = PhonesModel()
    private val mTable = JTable(mModel)
    private val mRemove = JButton(Texts.get("devices.remove"))
    private val mEmpty = plain(Texts.get("devices.none"))
    private val mPairStatus = JLabel(" ")
    private lateinit var mDialog: JDialog

    private fun show() {
        mTable.selectionModel.selectionMode = ListSelectionModel.SINGLE_SELECTION
        mTable.tableHeader.reorderingAllowed = false
        mTable.fillsViewportHeight = true
        (mTable.getDefaultRenderer(Any::class.java) as? JComponent)?.putClientProperty("html.disable", true)
        mTable.columnModel.getColumn(0).preferredWidth = 200
        mTable.columnModel.getColumn(1).preferredWidth = 150
        mTable.columnModel.getColumn(2).preferredWidth = 150
        mTable.selectionModel.addListSelectionListener { mRemove.isEnabled = mTable.selectedRow >= 0 }
        val lScroll = JScrollPane(mTable, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER)
        // about eight phones in view, more by scrolling
        lScroll.preferredSize = Dimension(520, mTable.tableHeader.preferredSize.height + mTable.rowHeight * 8 + 4)

        mRemove.isEnabled = false
        mRemove.addActionListener { removeSelected() }

        val lPair = JButton(Texts.get("devices.pair"))
        lPair.addActionListener {
            security.window.open()
            mPairStatus.text = Texts.get("devices.pairOpen")
        }
        mPairStatus.putClientProperty("FlatLaf.styleClass", "dim")

        val lKey = plain(Texts.format("devices.key", Fingerprint.short(security.identity.fingerprint)))
        lKey.putClientProperty("FlatLaf.styleClass", "dim")

        val lButtons = JPanel(BorderLayout(12, 0))
        lButtons.isOpaque = false
        lButtons.add(lPair, BorderLayout.LINE_START)
        lButtons.add(mRemove, BorderLayout.LINE_END)

        val lBottom = JPanel()
        lBottom.layout = BoxLayout(lBottom, BoxLayout.Y_AXIS)
        lBottom.isOpaque = false
        lBottom.add(left(lButtons))
        lBottom.add(Box.createVerticalStrut(6))
        lBottom.add(left(mPairStatus))
        lBottom.add(Box.createVerticalStrut(12))
        lBottom.add(left(lKey))

        val lPanel = JPanel(BorderLayout(0, 10))
        lPanel.isOpaque = false
        lPanel.add(mEmpty, BorderLayout.NORTH)
        lPanel.add(lScroll, BorderLayout.CENTER)
        lPanel.add(lBottom, BorderLayout.SOUTH)

        refresh()
        val lPane = JOptionPane(lPanel, JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION, null,
            arrayOf<Any>(Texts.get("log.close")))
        mDialog = ServerParams.dialogOf(owner, lPane, Texts.get("devices.title"))
        mDialog.isResizable = true
        val lTimer = Timer(REFRESH_MS) { refresh() }
        lTimer.start()
        mDialog.pack()
        mDialog.setLocationRelativeTo(owner)
        mDialog.isVisible = true   // modal: returns once closed
        lTimer.stop()
        mDialog.dispose()
    }

    /** Shows the list as it is now, the selected phone kept selected. */
    private fun refresh() {
        val lPhones = try {
            security.phones.all().sortedByDescending { it.lastSeen }
        } catch (e: Exception) {
            println("phones: list not read: $e")
            return
        }
        if (lPhones.map { listOf(it.fingerprint, it.name, it.lastSeen) } ==
            mModel.phones.map { listOf(it.fingerprint, it.name, it.lastSeen) }) {
            return
        }
        val lSelected = mModel.phones.getOrNull(mTable.selectedRow)?.fingerprint
        mModel.phones = lPhones
        mModel.fireTableDataChanged()
        val lRow = lPhones.indexOfFirst { it.fingerprint == lSelected }
        if (lRow >= 0) {
            mTable.setRowSelectionInterval(lRow, lRow)
        }
        mEmpty.isVisible = lPhones.isEmpty()
    }

    private fun removeSelected() {
        val lPhone = mModel.phones.getOrNull(mTable.selectedRow) ?: return
        val lConfirm = JOptionPane(Texts.format("devices.removeConfirm", lPhone.name), JOptionPane.QUESTION_MESSAGE,
            JOptionPane.YES_NO_OPTION)
        val lDialog = ServerParams.dialogOf(mDialog, lConfirm, Texts.get("devices.title"))
        lDialog.isVisible = true
        lDialog.dispose()
        if (Integer.valueOf(JOptionPane.YES_OPTION) != lConfirm.value) {
            return
        }
        security.phones.remove(lPhone.fingerprint)
        // it may be driving the computer right now: not one more command
        App.getServerConn()?.disconnect(lPhone.fingerprint)
        println("phones: ${lPhone.name} removed, " + Fingerprint.short(lPhone.fingerprint))
        refresh()
    }

    private class PhonesModel : AbstractTableModel() {
        var phones: List<PhoneList.Phone> = emptyList()

        private val mColumns = listOf(Texts.get("devices.name"), Texts.get("devices.lastSeen"), Texts.get("devices.keyColumn"))

        override fun getRowCount(): Int = phones.size
        override fun getColumnCount(): Int = mColumns.size
        override fun getColumnName(column: Int): String = mColumns[column]
        override fun isCellEditable(row: Int, column: Int): Boolean = false

        override fun getValueAt(row: Int, column: Int): Any {
            val lPhone = phones[row]
            return when (column) {
                0 -> lPhone.name
                1 -> date(lPhone.lastSeen)
                else -> Fingerprint.short(lPhone.fingerprint)
            }
        }
    }

    companion object {
        private const val REFRESH_MS = 2000

        /** The list, modal over [owner]; nothing when the server has no key (it does not listen). */
        @JvmStatic
        fun open(owner: Component?) {
            val lSecurity = App.getServerConn()?.security ?: return
            PhonesDialog(owner, lSecurity).show()
        }

        /** A label that never reads its text as HTML. */
        private fun plain(text: String): JLabel = JLabel(text).apply { putClientProperty("html.disable", true) }

        private fun left(component: JComponent): JComponent {
            component.alignmentX = Component.LEFT_ALIGNMENT
            return component
        }

        // Western digits, as everywhere in the windows (Texts.format)
        private fun date(ms: Long): String =
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT,
                Locale.Builder().setLocale(Locale.getDefault()).setUnicodeLocaleKeyword("nu", "latn").build())
                .format(Date(ms))
    }
}
