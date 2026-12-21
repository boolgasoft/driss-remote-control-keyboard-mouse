package boolgasoft.driss.ui;

import java.awt.BorderLayout;
import java.awt.FileDialog;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.WindowConstants;
import boolgasoft.driss.App;
import boolgasoft.driss.device.LayoutDetector;
import boolgasoft.driss.tools.Environnment;
import boolgasoft.driss.tools.Environnment.OsFamily;
import boolgasoft.driss.tools.LogFile;

/**
 * The server log, as it is when the window opens (no live update: it stays still while
 * one reads it). Modal; the keyboard check opens from it, modal too, and keeps the screen
 * to itself.
 */
public class LogDlg extends JDialog {

    private final JTextArea mTextArea;

    public LogDlg(Frame pOwner) {
        super(pOwner, ServerParams.titled(Texts.get("log.title")), true);
        this.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);

        mTextArea = new JTextArea();
        mTextArea.setEditable(false);
        mTextArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, mTextArea.getFont().getSize()));
        // the title bar of the server's dialogs (light grey); the text keeps the theme's
        // dark field, light text
        ServerParams.dress(this, null);
        this.getContentPane().add(new JScrollPane(mTextArea), BorderLayout.CENTER);

        int lShortcut = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        JMenu lFileMenu = new JMenu(Texts.get("log.file"));
        lFileMenu.setMnemonic(KeyEvent.VK_F);
        lFileMenu.add(item(Texts.get("log.reload"), KeyEvent.VK_R, lShortcut, this::reload));
        lFileMenu.add(item(Texts.get("log.saveAs"), KeyEvent.VK_S, lShortcut, this::saveAs));
        lFileMenu.add(item(Texts.get("log.copyAll"), KeyEvent.VK_C, lShortcut | KeyEvent.SHIFT_DOWN_MASK, this::copyAll));
        lFileMenu.addSeparator();
        // no shortcut: nothing to undo it
        JMenuItem lClear = new JMenuItem(Texts.get("log.clear"));
        lClear.addActionListener(e -> clear());
        lFileMenu.add(lClear);
        lFileMenu.addSeparator();
        // A technical tool, kept out of the main window: its details are in this log,
        // read again when the check window closes.
        JMenuItem lCheck = new JMenuItem(Texts.get("log.check"));
        lCheck.addActionListener(e -> {
            new KeyboardCheckDlg(this);
            reload();
        });
        lFileMenu.add(lCheck);
        lFileMenu.addSeparator();
        lFileMenu.add(item(Texts.get("log.close"), KeyEvent.VK_W, lShortcut, this::dispose));
        JMenuBar lMenuBar = new JMenuBar();
        // in the light grey title bar (FlatLaf puts the menu bar there): dark text. FlatLaf
        // draws a menu of the bar in the bar's colour, not the menu's own. A plain Color: the
        // theme's is a UIResource, which Swing puts back to the default when the UI reinstalls
        java.awt.Color lDark = new java.awt.Color(
                javax.swing.UIManager.getColor("Driss.dialog.menuForeground").getRGB());
        java.awt.Color lLight = new java.awt.Color(
                javax.swing.UIManager.getColor("Driss.dialog.foreground").getRGB());
        lMenuBar.setForeground(lDark);
        // light under the mouse or open, on the hover's dark background: FlatLaf changes the
        // text only when the menu is open, and takes it from the bar
        lFileMenu.getModel().addChangeListener(e -> {
            javax.swing.ButtonModel lModel = lFileMenu.getModel();
            java.awt.Color lColor = (lModel.isRollover() || lModel.isSelected() || lModel.isArmed()) ? lLight : lDark;
            if (!lColor.equals(lMenuBar.getForeground())) {
                lMenuBar.setForeground(lColor);
            }
        });
        lMenuBar.add(lFileMenu);
        this.setJMenuBar(lMenuBar);

        reload();
        this.applyComponentOrientation(Texts.orientation());
        // the log is in English, a trace for the developer: left to right in every language
        mTextArea.getParent().getParent().applyComponentOrientation(java.awt.ComponentOrientation.LEFT_TO_RIGHT);
        this.setSize(800, 500);
        this.setLocationRelativeTo(pOwner);
        this.setVisible(true);
    }

    private static JMenuItem item(String pText, int pKey, int pModifiers, Runnable pAction) {
        JMenuItem lItem = new JMenuItem(pText);
        lItem.setAccelerator(KeyStroke.getKeyStroke(pKey, pModifiers));
        lItem.addActionListener(e -> pAction.run());
        return lItem;
    }

    /** Reads the log again, and shows its end: the latest lines are the ones wanted. */
    private void reload() {
        System.out.flush();
        String lText;
        if (LogFile.getFile() == null) {
            lText = Texts.get("log.noFile");
        } else {
            try {
                lText = LogFile.read();
            } catch (IOException e) {
                lText = Texts.format("log.readFailed", e);
            }
        }
        mTextArea.setText(lText);
        mTextArea.setCaretPosition(lText.length());
    }

    private void saveAs() {
        String lName = "driss-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date())
                + ".log";
        File lFile;
        if (Environnment.getOsFamily() == OsFamily.MACINTOSH) {
            // The native save panel: macOS protects Desktop, Documents and Downloads, and only
            // a file chosen in its own panel may be written there (a JFileChooser is refused).
            // It asks itself before replacing a file.
            FileDialog lDialog = new FileDialog(this, Texts.get("log.saveAs"), FileDialog.SAVE);
            lDialog.setFile(lName);
            lDialog.setVisible(true);
            if (lDialog.getFile() == null) {
                return;
            }
            lFile = new File(lDialog.getDirectory(), lDialog.getFile());
        } else {
            // in the colours of the server's dialogs
            JFileChooser lChooser = new JFileChooser() {
                @Override
                protected JDialog createDialog(java.awt.Component pParent) {
                    JDialog lDialog = super.createDialog(pParent);
                    ServerParams.dress(lDialog, this);
                    return lDialog;
                }
            };
            lChooser.setSelectedFile(new File(lName));
            if (lChooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
                return;
            }
            lFile = lChooser.getSelectedFile();
            if (lFile.exists() && !ServerParams.confirm(this,
                    Texts.format("log.replace", lFile.getName()), Texts.get("log.saveAs"))) {
                return;
            }
        }
        try {
            Files.write(lFile.toPath(), mTextArea.getText().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            ServerParams.message(this, Texts.format("log.saveFailed", e), Texts.get("log.saveAs"),
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Empties the log, to start a test on an empty one. The version and the probe's current
     * state are written again: a test log must say what it was made with.
     */
    private void clear() {
        if (!ServerParams.confirm(this, Texts.get("log.clearConfirm"), Texts.get("log.clear"))) {
            return;
        }
        try {
            LogFile.clear();
        } catch (IOException e) {
            ServerParams.message(this, Texts.format("log.clearFailed", e), Texts.get("log.clear"),
                    JOptionPane.ERROR_MESSAGE);
            return;
        }
        System.out.println(App.getLongName() + " " + App.VERSION.describe());
        LayoutDetector.logAgain();
        reload();
    }

    private void copyAll() {
        Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(mTextArea.getText()), null);
    }
}
