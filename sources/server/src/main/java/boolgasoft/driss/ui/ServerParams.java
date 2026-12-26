package boolgasoft.driss.ui;

import javax.swing.*;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.ComponentOrientation;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.prefs.Preferences;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;

import boolgasoft.driss.protocol.CommandConnection;
import boolgasoft.driss.App;
import boolgasoft.driss.server.ServerConnection;
import boolgasoft.driss.update.UpdateCheck;
import boolgasoft.driss.update.UpdateInstall;

/**
 * The server's window: what the user comes for -- the address to type in the device, and
 * whether the server listens -- then the phones allowed and the log.
 *
 * In the colours of the client's graphite skin: FlatLaf, its dark look recoloured
 * (themes/FlatDarkLaf.properties), and a slate header with the icon. Every colour is in the
 * theme: here, a component gets a style class ("FlatLaf.styleClass") or a Driss.* key.
 */
public class ServerParams extends JFrame {

    /**
     * On a component of a dialog: left to right in every language (a password, an address),
     * whatever the orientation the dialog gives all it holds.
     */
    private static final String LEFT_TO_RIGHT = "Driss.leftToRight";

    /** Wide enough for the title in the window's title bar (LXDE's included). */
    private static final int WIDTH = 440;

    private final Preferences preferences;

    private final JLabel mStatusLabel;
    /** macOS: where to give the Accessibility permission, while the server waits for it. */
    private final JPanel mAccessibilityRow;
    private final JPanel mAddressesPanel;
    private final JLabel mAddressTitle;
    private final JLabel mPortLabel;
    private final JPanel mUpdateRow;
    private final JLabel mUpdateLabel;
    private final JButton mUpdateButton;

    /** The newer release shown, null when none; true while it downloads and installs. */
    private UpdateCheck.Release mUpdate;
    private boolean mUpdating;

    /** What the window shows now: nothing is laid out again while it stays the same. */
    private String mShown;

    /** The look of every window of the server: called once, before any of them. */
    public static void installLook() {
        setX11ApplicationName(App.getLongName());
        try {
            FlatLaf.registerCustomDefaultsSource("boolgasoft.driss.ui.themes");
            FlatDarkLaf.setup();
        } catch (Throwable e) {
            // the windows keep Swing's own look: they still work
            System.out.println("look of the windows not installed: " + e);
        }
    }

    /**
     * Under X11, the name a desktop shows for the application (GNOME's task bar) is the class
     * of its windows (WM_CLASS); Java puts its main class there, "boolgasoft-driss-App", and
     * offers no setting. The field it takes it from, set before the first window: allowed by
     * the jar's manifest (Add-Opens java.desktop/sun.awt.X11). Elsewhere, or if Java changes
     * this field, nothing happens: the name stays Java's.
     */
    private static void setX11ApplicationName(String pName) {
        java.awt.Toolkit lToolkit = java.awt.Toolkit.getDefaultToolkit();
        if (!lToolkit.getClass().getName().equals("sun.awt.X11.XToolkit")) {
            return;
        }
        try {
            java.lang.reflect.Field lField = lToolkit.getClass().getDeclaredField("awtAppClassName");
            lField.setAccessible(true);
            lField.set(null, pName);
        } catch (Throwable e) {
            System.out.println("application name under X11 not set: " + e);
        }
    }

    public ServerParams() {
        this.setTitle(App.getLongName());
        // the system picks the size it shows (title bar, task bar, Alt + Tab)
        this.setIconImages(AppIcons.all());

        JFrame lThis = this;

        // closing the window stops the server: asked first (windowClosing below)
        this.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        // its size follows its content: nothing to gain by stretching it
        this.setResizable(false);

        this.addWindowStateListener(e -> {
            if ((e.getNewState() & Frame.ICONIFIED) == Frame.ICONIFIED) {
                App.hideMenu();
            }
        });
        // the addresses may have changed since (another network): read again at each showing
        this.addWindowListener(new WindowAdapter() {
            @Override
            public void windowActivated(WindowEvent e) {
                refresh();
            }

            @Override
            public void windowClosing(WindowEvent e) {
                if (confirmQuit(lThis)) {
                    App.exit();
                }
            }
        });

        this.preferences = App.getPreferences();
        this.getContentPane().setLayout(new BorderLayout());

        //----------------------------------------------------------------------------
        // Header: the icon, the name, the version
        //----------------------------------------------------------------------------

        JPanel lHeader = new JPanel(new BorderLayout(14, 0));
        style(lHeader, "header");
        lHeader.setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));
        JLabel lIcon = new JLabel(new ImageIcon(AppIcons.at(48)));
        lHeader.add(lIcon, BorderLayout.LINE_START);
        // one under the other, each at its own height (the name is larger)
        JPanel lNames = new JPanel();
        lNames.setLayout(new BoxLayout(lNames, BoxLayout.Y_AXIS));
        lNames.setOpaque(false);
        JLabel lName = new JLabel(App.getName());
        style(lName, "headerName");
        // what the name stands for: a proper name, not translated (as on the phone)
        JLabel lFullName = new JLabel(App.getFullName());
        style(lFullName, "headerFullName");
        JLabel lVersion = new JLabel(Texts.format("server.subtitle", App.VERSION));
        style(lVersion, "headerVersion");
        // the detail (protocols) in the tooltip
        lVersion.setToolTipText(Texts.versionDetail());
        lNames.add(left(lName));
        lNames.add(left(lFullName));
        lNames.add(Box.createVerticalStrut(3));
        lNames.add(left(lVersion));
        lHeader.add(lNames, BorderLayout.CENTER);
        this.add(lHeader, BorderLayout.NORTH);

        //----------------------------------------------------------------------------
        // Body: the state, the addresses, the port
        //----------------------------------------------------------------------------

        JPanel lBody = new JPanel();
        lBody.setLayout(new BoxLayout(lBody, BoxLayout.Y_AXIS));
        lBody.setBorder(BorderFactory.createEmptyBorder(18, 18, 10, 18));

        mStatusLabel = new JLabel(" ");
        lBody.add(left(mStatusLabel));

        // macOS: hidden unless the server waits for the Accessibility permission (App)
        mAccessibilityRow = new JPanel();
        mAccessibilityRow.setLayout(new BoxLayout(mAccessibilityRow, BoxLayout.Y_AXIS));
        mAccessibilityRow.add(Box.createVerticalStrut(8));
        JLabel lAccessibilityHint = new JLabel(Texts.get("mac.accessibilityHint"));
        style(lAccessibilityHint, "dim");
        mAccessibilityRow.add(left(lAccessibilityHint));
        mAccessibilityRow.add(Box.createVerticalStrut(8));
        JButton lOpenSettings = new JButton(Texts.get("mac.openAccessibility"));
        lOpenSettings.addActionListener(e -> boolgasoft.driss.tools.MacSetup.openAccessibilitySettings());
        mAccessibilityRow.add(left(lOpenSettings));
        mAccessibilityRow.setVisible(false);
        lBody.add(left(mAccessibilityRow));
        lBody.add(Box.createVerticalStrut(18));

        mAddressTitle = new JLabel(Texts.get("server.addressLabel"));
        style(mAddressTitle, "dim");
        lBody.add(left(mAddressTitle));
        lBody.add(Box.createVerticalStrut(6));

        mAddressesPanel = new JPanel();
        mAddressesPanel.setLayout(new BoxLayout(mAddressesPanel, BoxLayout.Y_AXIS));
        lBody.add(left(mAddressesPanel));
        lBody.add(Box.createVerticalStrut(12));

        JPanel lPortRow = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        mPortLabel = new JLabel();
        style(mPortLabel, "dim");
        lPortRow.add(mPortLabel);
        lPortRow.add(Box.createHorizontalStrut(10));
        JButton lChangePort = new JButton(Texts.get("server.change"));
        // lighter than the two buttons below: the body's background, a violet outline always
        style(lChangePort, "link");
        lChangePort.addActionListener(e -> changePort(lThis));
        lPortRow.add(lChangePort);
        lBody.add(left(lPortRow));

        // a newer version: hidden until one is found (UpdateCheck)
        mUpdateRow = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        mUpdateLabel = new JLabel();
        mUpdateRow.add(mUpdateLabel);
        mUpdateRow.add(Box.createHorizontalStrut(10));
        mUpdateButton = new JButton();
        style(mUpdateButton, "link");
        mUpdateButton.addActionListener(e -> updateClicked(lThis));
        mUpdateRow.add(mUpdateButton);
        mUpdateRow.setVisible(false);
        lBody.add(Box.createVerticalStrut(12));
        lBody.add(left(mUpdateRow));
        lBody.add(Box.createVerticalStrut(8));
        JCheckBox lCheckUpdates = new JCheckBox(Texts.get("update.check"), UpdateCheck.isEnabled());
        lCheckUpdates.addItemListener(e -> UpdateCheck.setEnabled(lCheckUpdates.isSelected()));
        lBody.add(left(lCheckUpdates));
        // macOS, DRISS.app: no installer to ask it, the app's LaunchAgent (MacSetup)
        if (boolgasoft.driss.tools.MacSetup.isApp()) {
            JCheckBox lSession = new JCheckBox(Texts.get("mac.startWithSession"),
                    boolgasoft.driss.tools.MacSetup.startsWithSession());
            lSession.addItemListener(e ->
                    boolgasoft.driss.tools.MacSetup.setStartsWithSession(lSession.isSelected()));
            lBody.add(left(lSession));
            // no uninstaller on macOS: the app to the bin leaves its files behind
            lBody.add(Box.createVerticalStrut(8));
            JButton lUninstall = new JButton(Texts.get("mac.uninstall"));
            style(lUninstall, "link");
            lUninstall.addActionListener(e -> uninstallMac(lThis));
            lBody.add(left(lUninstall));
        }
        this.add(lBody, BorderLayout.CENTER);

        //----------------------------------------------------------------------------
        // Buttons: the phones allowed, the log (and from it, the keyboard check)
        //----------------------------------------------------------------------------

        JPanel lButtons = new JPanel(new GridLayout(1, 2, 12, 0));
        lButtons.setBorder(BorderFactory.createEmptyBorder(12, 18, 18, 18));
        JButton lPhonesButton = new JButton(Texts.get("server.devices"));
        lPhonesButton.addActionListener(e -> PhonesDialog.open(lThis));
        lButtons.add(lPhonesButton);
        JButton lLogButton = new JButton(Texts.get("server.log"));
        lLogButton.addActionListener(e -> new LogDlg(lThis));
        lButtons.add(lLogButton);
        this.add(lButtons, BorderLayout.SOUTH);

        refresh();
        this.applyComponentOrientation(Texts.orientation());
        fitSize();
        this.setLocationRelativeTo(null);
    }

    /**
     * "Do you really want to quit?", on the header's slate: in the window's dark grey, over
     * the window, it could not be told from it. Dark buttons, so that they stand out on it.
     */
    static boolean confirmQuit(java.awt.Component pOwner) {
        JOptionPane lPane = new JOptionPane(Texts.get("server.quitConfirm"), JOptionPane.QUESTION_MESSAGE,
                JOptionPane.YES_NO_OPTION);
        show(pOwner, lPane, App.getLongName());
        return Integer.valueOf(JOptionPane.YES_OPTION).equals(lPane.getValue());
    }

    /**
     * A dialog of the main window, in the theme's dialog colours (Driss.dialog.*): over the
     * window's dark grey, a dialog of the same grey could not be told from it.
     */
    private static void show(java.awt.Component pOwner, JOptionPane pPane, String pTitle) {
        JDialog lDialog = dialogOf(pOwner, pPane, pTitle);
        lDialog.setVisible(true);
        lDialog.dispose();
    }

    /**
     * The dialog of a JOptionPane in the theme's dialog colours, not shown yet: for the
     * dialogs of the main window, and those of the startup (StartupWarning), without owner.
     */
    static JDialog dialogOf(java.awt.Component pOwner, JOptionPane pPane, String pTitle) {
        JDialog lDialog = pPane.createDialog(pOwner, titled(pTitle));
        pPane.applyComponentOrientation(Texts.orientation());
        dress(lDialog, pPane);
        return lDialog;
    }

    /**
     * A window's title, with the program's name first: a code, a question, shown over other
     * programs' windows, must say who asks (the colours alone do not).
     */
    static String titled(String pTitle) {
        return pTitle.startsWith(App.getName()) ? pTitle : App.getName() + " - " + pTitle;
    }

    /**
     * The theme's dialog colours on a dialog: its title bar, its background, and what
     * pContent holds (null: the title bar only, for a window that paints its own content).
     */
    static void dress(JDialog pDialog, java.awt.Component pContent) {
        Color lBackground = UIManager.getColor("Driss.dialog.background");
        if (pContent != null) {
            paintDialog(pContent, lBackground, UIManager.getColor("Driss.dialog.foreground"));
            pDialog.getContentPane().setBackground(lBackground);
        }
        // its title bar, when FlatLaf draws it (Windows)
        pDialog.getRootPane().putClientProperty("JRootPane.titleBarBackground",
                UIManager.getColor("Driss.dialog.titleBackground"));
        pDialog.getRootPane().putClientProperty("JRootPane.titleBarForeground",
                UIManager.getColor("Driss.dialog.titleForeground"));
    }

    /** A message in the theme's dialog colours (JOptionPane.showMessageDialog's). */
    static void message(java.awt.Component pOwner, Object pMessage, String pTitle, int pType) {
        show(pOwner, new JOptionPane(pMessage, pType), pTitle);
    }

    /** Yes or no, in the theme's dialog colours: true for yes. */
    static boolean confirm(java.awt.Component pOwner, Object pMessage, String pTitle) {
        JOptionPane lPane = new JOptionPane(pMessage, JOptionPane.QUESTION_MESSAGE, JOptionPane.YES_NO_OPTION);
        show(pOwner, lPane, pTitle);
        return Integer.valueOf(JOptionPane.YES_OPTION).equals(lPane.getValue());
    }

    /** The dialog's colours on a component and all it holds; the buttons dark. */
    private static void paintDialog(java.awt.Component pComponent, Color pBackground, Color pForeground) {
        if (pComponent instanceof JButton) {
            // a button with a text is dark; an icon alone (the file chooser's: up, home, new
            // folder) keeps its look, flat on the dialog's background
            if (((JButton) pComponent).getText() != null && !((JButton) pComponent).getText().isEmpty()) {
                style((JButton) pComponent, "dark");
            }
            return;
        }
        if (pComponent instanceof javax.swing.table.JTableHeader) {
            // dark like the buttons: a table's titles stand out over its rows
            ((JComponent) pComponent).putClientProperty("FlatLaf.styleClass", "dark");
            return;
        }
        if (pComponent instanceof javax.swing.AbstractButton) {
            // a toggle (the file chooser's list and details): a background set here would
            // stop the theme's hover and selection colours
            return;
        }
        if ((pComponent instanceof JComponent)
                && Boolean.TRUE.equals(((JComponent) pComponent).getClientProperty(LEFT_TO_RIGHT))) {
            pComponent.setComponentOrientation(ComponentOrientation.LEFT_TO_RIGHT);
        }
        if (pComponent instanceof javax.swing.text.JTextComponent) {
            return;     // a field keeps its dark background: readable on the dialog's
        }
        if (pComponent instanceof javax.swing.JProgressBar) {
            return;     // its dark track, seen on the slate
        }
        pComponent.setBackground(pBackground);
        if (pComponent instanceof JLabel) {
            pComponent.setForeground(pForeground);
        }
        if (pComponent instanceof java.awt.Container) {
            for (java.awt.Component lChild : ((java.awt.Container) pComponent).getComponents()) {
                paintDialog(lChild, pBackground, pForeground);
            }
        }
    }

    /** A style class of the theme ([style]Type.name in themes/FlatDarkLaf.properties). */
    private static <T extends JComponent> T style(T pComponent, String pStyleClass) {
        pComponent.putClientProperty("FlatLaf.styleClass", pStyleClass);
        return pComponent;
    }

    /** A component at the start of its line, in a vertical box. */
    private static JComponent left(JComponent pComponent) {
        pComponent.setAlignmentX(LEFT_ALIGNMENT);
        return pComponent;
    }

    /**
     * The state and the addresses, read now. Three cases kept apart: the port could not be
     * opened, the server listens but the computer has no network, or it listens.
     *
     * Called each time the window is shown (App.showMenu) -- it was built before the server
     * opened its port -- and when it is activated. Under macOS the server lives in the menu
     * bar, and showing its window does not activate it: the window kept "port unavailable".
     */
    public void refresh() {
        ServerConnection lConn = App.getServerConn();
        int lPort = (lConn != null) ? lConn.getListeningPort()
                : preferences.getInt("port", CommandConnection.DEFAULT_PORT);
        mPortLabel.setText(Texts.format("server.portLine", lPort));

        List<String> lAddresses = (lConn != null && lConn.isListening()) ? tcpListenAddresses() : List.of();
        // at each activation (back from the log...): only when something changed, else the
        // window is left as it is -- laid out again, it flickered under LXDE
        boolean lWaits = App.waitsForAccessibility();
        String lShown = lPort + " " + (lConn != null && lConn.isListening()) + " " + lAddresses + " " + lWaits
                + " " + App.isStarting();
        if (lShown.equals(mShown)) {
            return;
        }
        mShown = lShown;
        mAccessibilityRow.setVisible(lWaits);
        if (lWaits) {
            setStatus(Texts.get("mac.waitingAccessibility"), "Driss.statusWarning");
            mStatusLabel.setToolTipText(null);
        } else if (App.isStarting()) {
            setStatus(Texts.get("server.statusStarting"), "Driss.statusWarning");
            mStatusLabel.setToolTipText(null);
        } else if (lConn == null || !lConn.isListening()) {
            setStatus(Texts.format("server.statusPortFailed", lPort), "Driss.statusWarning");
            // one line in a tooltip: the line break is for the startup dialog
            mStatusLabel.setToolTipText(Texts.format("server.portFailed", lPort).replace('\n', ' '));
        } else if (lAddresses.isEmpty()) {
            setStatus(Texts.get("server.noNetwork"), "Driss.statusWarning");
            mStatusLabel.setToolTipText(null);
        } else {
            setStatus(Texts.get("server.statusListening"), "Driss.statusOk");
            mStatusLabel.setToolTipText(null);
        }

        mAddressTitle.setVisible(!lAddresses.isEmpty());
        mAddressesPanel.removeAll();
        for (String lAddress : lAddresses) {
            mAddressesPanel.add(left(addressRow(lAddress)));
            mAddressesPanel.add(Box.createVerticalStrut(6));
        }
        mAddressesPanel.revalidate();
        if (this.isDisplayable()) {
            fitSize();
        }
    }

    /** At least WIDTH wide, as high as its content: set in one go, without pack() first. */
    private void fitSize() {
        if (!this.isDisplayable()) {
            this.addNotify();    // the frame's insets, as pack() would
        }
        Dimension lPreferred = this.getPreferredSize();
        this.setSize(new Dimension(Math.max(WIDTH, lPreferred.width), lPreferred.height));
        this.validate();
    }

    /** The dot in the colour of the theme's key, the text in the usual one. */
    private void setStatus(String pText, String pDotKey) {
        Color lDot = UIManager.getColor(pDotKey);
        mStatusLabel.setText("<html><span style='color:#" + String.format("%06X", lDot.getRGB() & 0xFFFFFF)
                + "'>&#9679;</span>&nbsp; " + pText + "</html>");
    }

    /** One address: large, in a selectable field, with a button that copies it. */
    private JComponent addressRow(String pAddress) {
        JPanel lRow = new JPanel(new BorderLayout(6, 0));
        JTextField lField = new JTextField(pAddress);
        lField.setEditable(false);
        lField.setFont(new Font(Font.MONOSPACED, Font.BOLD, lField.getFont().getSize() + 4));
        lRow.add(lField, BorderLayout.CENTER);
        JButton lCopy = new JButton(Texts.get("server.copy"));
        lCopy.addActionListener(e -> Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(pAddress), null));
        lRow.add(lCopy, BorderLayout.LINE_END);
        lRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, lRow.getPreferredSize().height));
        // the rows come after the window was oriented: the language's direction, but the
        // address itself left to right in every language
        lRow.applyComponentOrientation(Texts.orientation());
        lField.setComponentOrientation(ComponentOrientation.LEFT_TO_RIGHT);
        return lRow;
    }

    /**
     * A newer release: "Version 2.2 available", and "Install" (the installed program, on
     * Windows) or "View" (its page, in the browser). On the event thread.
     */
    public void showUpdate(UpdateCheck.Release pRelease) {
        if (mUpdating) {
            return;     // the one being installed stays shown
        }
        mUpdate = pRelease;
        mUpdateLabel.setText(Texts.format("update.available", pRelease.getVersion()));
        mUpdateButton.setText(Texts.get(pRelease.getInstallable() ? "update.install" : "update.view"));
        mUpdateButton.setVisible(true);
        mUpdateRow.setVisible(true);
        if (this.isDisplayable()) {
            fitSize();
        }
    }

    private void updateClicked(JFrame pOwner) {
        UpdateCheck.Release lRelease = mUpdate;
        if (lRelease == null || mUpdating) {
            return;
        }
        if (!lRelease.getInstallable()) {
            openPage(pOwner, lRelease.getPageUrl());
            return;
        }
        if (!confirm(pOwner, Texts.format("update.confirm", lRelease.getVersion()), Texts.get("update.title"))) {
            return;
        }
        mUpdating = true;
        mUpdateButton.setVisible(false);
        Thread lThread = new Thread(() -> {
            try {
                UpdateInstall.install(lRelease, pStep -> {
                    String lKey = (pStep == UpdateInstall.Step.DOWNLOADING) ? "update.downloading" : "update.installing";
                    SwingUtilities.invokeLater(() -> {
                        // two lines rather than a wider window
                        mUpdateLabel.setText("<html>" + Texts.format(lKey, lRelease.getVersion())
                                .replace("\n", "<br>") + "</html>");
                        fitSize();
                    });
                    return kotlin.Unit.INSTANCE;
                });
                // the installer runs: it closes this server, then starts the new one
            } catch (Exception e) {
                System.out.println("update failed: " + e);
                String lMessage = (e instanceof UpdateInstall.Failure)
                        ? Texts.format(((UpdateInstall.Failure) e).getTextKey(), ((UpdateInstall.Failure) e).getDetail())
                        : Texts.format("update.failedDownload", e.getMessage() != null ? e.getMessage() : e.toString());
                SwingUtilities.invokeLater(() -> {
                    mUpdating = false;
                    showUpdate(lRelease);
                    message(pOwner, lMessage, Texts.get("update.title"), JOptionPane.ERROR_MESSAGE);
                });
            }
        }, "update install");
        lThread.setDaemon(true);
        lThread.start();
    }

    /** The release's page, in the browser; its address in a message if there is none. */
    private static void openPage(java.awt.Component pOwner, String pUrl) {
        try {
            java.awt.Desktop.getDesktop().browse(java.net.URI.create(pUrl));
        } catch (Exception e) {
            JTextField lField = new JTextField(pUrl);
            lField.setEditable(false);
            lField.putClientProperty(LEFT_TO_RIGHT, Boolean.TRUE);
            message(pOwner, lField, Texts.get("update.title"), JOptionPane.INFORMATION_MESSAGE);
        }
    }

    /** macOS: removes DRISS from this account, after a confirmation, then quits. */
    private void uninstallMac(JFrame pOwner) {
        if (!confirm(pOwner, Texts.get("mac.uninstallConfirm"), Texts.get("mac.uninstall"))) {
            return;
        }
        String lFailed = boolgasoft.driss.tools.MacSetup.uninstall(
                boolgasoft.driss.pairing.MachineIdentity.defaultFolder(), App.getPreferences());
        if (lFailed != null) {
            message(pOwner, Texts.format("mac.uninstallFailed", lFailed), Texts.get("mac.uninstall"),
                    JOptionPane.WARNING_MESSAGE);
        }
        App.exit();
    }

    private void changePort(JFrame pOwner) {
        int lPort = preferences.getInt("port", CommandConnection.DEFAULT_PORT);
        JOptionPane lInput = new JOptionPane(Texts.get("server.port"), JOptionPane.QUESTION_MESSAGE,
                JOptionPane.OK_CANCEL_OPTION);
        lInput.setWantsInput(true);
        lInput.setInitialSelectionValue(String.valueOf(lPort));
        show(pOwner, lInput, Texts.get("server.port"));
        Object lValue = lInput.getInputValue();
        if (!Integer.valueOf(JOptionPane.OK_OPTION).equals(lInput.getValue())
                || !(lValue instanceof String)) {
            return;     // cancelled
        }
        String lNewText = (String) lValue;
        int lNewPort;
        try {
            lNewPort = Integer.parseInt(lNewText.trim());
        } catch (NumberFormatException nfe) {
            lNewPort = -1;
        }
        if (lNewPort < 1 || lNewPort > 65535) {
            show(pOwner, new JOptionPane(Texts.get("server.portInvalid"), JOptionPane.ERROR_MESSAGE),
                    Texts.get("server.port"));
            return;
        }
        if (lNewPort != lPort) {
            preferences.putInt("port", lNewPort);
            Object lMessage = Texts.get("server.portRestart");
            if (lNewPort != CommandConnection.DEFAULT_PORT && ufwEnabled()) {
                // the installer opened the default port only, and the server is not root: the
                // command to type, in a field so that it can be copied
                JTextField lCommand = new JTextField("sudo ufw allow " + lNewPort + "/tcp");
                lCommand.setEditable(false);
                lCommand.putClientProperty(LEFT_TO_RIGHT, Boolean.TRUE);
                lMessage = new Object[] {lMessage, " ", Texts.get("server.portFirewall"), lCommand};
            }
            message(pOwner, lMessage, Texts.get("server.port"), JOptionPane.INFORMATION_MESSAGE);
        }
    }

    /**
     * Linux: ufw is on. Its status needs root, its configuration file does not. (Windows and
     * macOS allow the program, whatever its port.)
     */
    private static boolean ufwEnabled() {
        if (!boolgasoft.driss.update.ServerPackage.isLinux()) {
            return false;
        }
        try {
            return java.nio.file.Files.readAllLines(java.nio.file.Path.of("/etc/ufw/ufw.conf")).stream()
                    .anyMatch(pLine -> pLine.trim().equalsIgnoreCase("ENABLED=yes"));
        } catch (Exception e) {
            return false;   // no ufw
        }
    }

    /** The IPv4 addresses of the computer, loopback left out. */
    private static List<String> tcpListenAddresses() {
        List<String> lList = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> lInterfaces = NetworkInterface.getNetworkInterfaces();
            while (lInterfaces.hasMoreElements()) {
                Enumeration<InetAddress> lAddresses = lInterfaces.nextElement().getInetAddresses();
                while (lAddresses.hasMoreElements()) {
                    InetAddress lAddress = lAddresses.nextElement();
                    if (!lAddress.isLoopbackAddress() && !(lAddress instanceof Inet6Address)) {
                        lList.add(lAddress.getHostAddress());
                    }
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
        return lList;
    }
}
