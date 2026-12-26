package boolgasoft.driss;

import boolgasoft.driss.protocol.CommandConnection;
import boolgasoft.driss.protocol.ProgramVersion;
import boolgasoft.driss.server.ServerConnection;
import boolgasoft.driss.device.InputSimulator;
import boolgasoft.driss.tools.LogFile;
import boolgasoft.driss.tools.SingleInstance;
import boolgasoft.driss.ui.ServerParams;
import boolgasoft.driss.ui.AppTrayIcon;
import boolgasoft.driss.ui.StartupWarning;
import boolgasoft.driss.ui.Texts;

import java.awt.*;
import java.io.IOException;
import java.util.prefs.Preferences;

public class App {

    /**
     * Version of the server, set by hand: release.build.protocolMin.protocolMax.
     * Change it when we decide to (see CONTRIBUTING.md, "Changing the version").
     */
    public static final ProgramVersion VERSION = new ProgramVersion(BuildVersion.RELEASE, BuildVersion.BUILD,
            BuildVersion.PROTOCOL_MIN, BuildVersion.PROTOCOL_MAX);

    /**
     * Started without anybody asking for it (with the session): no window. Every other start
     * shows it, a launch by hand, the end of an installation or of an update.
     */
    public static final String HIDDEN = "--hidden";
    /** Windows, the installer: shows the window of the server it has just started, then ends. */
    private static final String SHOW = "--show";
    /** How long the installer's server has to start. */
    private static final long SHOW_WAIT_MS = 30_000;

    /** The window to show once the port has been tried (startDone). */
    private static boolean mShowAtStart;
    /** Until the port has been tried: the window, if asked for before, says so. */
    private static volatile boolean mStarting = true;

    private static Preferences mPreferences;
    private static AppTrayIcon mTrayIcon;
    private static InputSimulator mInpuSimulator;

    private static ServerParams mMenuFrame;

    private static ServerConnection mServerConn;
    /** macOS, DRISS.app: the port not opened yet, the Accessibility permission is missing. */
    private static volatile boolean mWaitsForAccessibility;

    private App() {
        //noop
    }
    
    private static void init(boolean pHidden) throws AWTException, IOException {
        System.out.println(getLongName() + " " + VERSION.describe());
        mPreferences = Preferences.userNodeForPackage(App.class);
        mShowAtStart = !pHidden;
        boolgasoft.driss.tools.LinuxSetup.atLaunch();
        boolgasoft.driss.tools.ScheduledStart.logMissingTasks();
        // what the last update did, refused or installed, in this log too
        boolgasoft.driss.update.UpdateLog.copyNewLines();

        mInpuSimulator = InputSimulator.create();

        // the look first: the texts given to Swing come after it, and stay
        boolgasoft.driss.ui.ServerParams.installLook();
        boolgasoft.driss.ui.Texts.installDefaults();
        // macOS, DRISS.app: the start with the session, asked at the first launch (before the
        // window, whose box shows the answer); then the Accessibility permission, if missing
        boolgasoft.driss.tools.MacSetup.atLaunch(
                () -> mPreferences.getBoolean("macSessionAsked", false),
                () -> {
                    boolean lStart = StartupWarning.ask(Texts.get("mac.askStartWithSession"));
                    mPreferences.putBoolean("macSessionAsked", true);
                    return lStart;
                });
        mWaitsForAccessibility = boolgasoft.driss.tools.MacSetup.waitsForAccessibility();
        mMenuFrame = new ServerParams();
        // launched again: macOS reopens the running DRISS.app instead of starting another;
        // elsewhere the second process asks this one (SingleInstance)
        if (java.awt.Desktop.isDesktopSupported()
                && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.APP_EVENT_REOPENED)) {
            java.awt.Desktop.getDesktop().addAppEventListener(
                    (java.awt.desktop.AppReopenedListener) pEvent -> showMenu());
        }
        SingleInstance.listenForShow(App::showMenu);

        try {
            mTrayIcon = new AppTrayIcon();
        } catch (Exception e) {
            mTrayIcon = null;
            mMenuFrame.setVisible(false);
        }

        if (mWaitsForAccessibility) {
            // macOS, DRISS.app without the Accessibility permission: the port opened once it is
            // given. macOS asks then one question at a time (the firewall's comes at the first
            // listening, and covered the Accessibility one), and the phone does not connect to a
            // server that can do nothing. The window says it, and is shown first; macOS's
            // dialog is asked once the window is in front: the window's activation goes on after
            // showMenu() returns, and covered a dialog asked at once.
            System.out.println("macOS: waiting for the Accessibility permission before listening");
            java.util.concurrent.atomic.AtomicBoolean lAsked = new java.util.concurrent.atomic.AtomicBoolean();
            Runnable lAsk = () -> {
                if (lAsked.compareAndSet(false, true)) {
                    boolgasoft.driss.tools.MacSetup.requestAccessibility(
                            () -> javax.swing.SwingUtilities.invokeLater(App::accessibilityGiven));
                }
            };
            mMenuFrame.addWindowListener(new java.awt.event.WindowAdapter() {
                @Override
                public void windowActivated(java.awt.event.WindowEvent pEvent) {
                    mMenuFrame.removeWindowListener(this);
                    once(500, lAsk);
                }
            });
            once(3000, lAsk);   // never activated: asked anyway
            mShowAtStart = false;
            mStarting = false;
            showMenu();
        } else {
            startListening();
            startDone();
        }

        // a newer version: in the window, and once in a notification of the icon (not again when
        // its package comes later)
        boolgasoft.driss.update.UpdateCheck.start((pRelease, pNewVersion) -> {
            javax.swing.SwingUtilities.invokeLater(() -> {
                mMenuFrame.showUpdate(pRelease);
                if (pNewVersion && mTrayIcon != null) {
                    mTrayIcon.notifyUpdate(pRelease.getVersion());
                }
            });
            return kotlin.Unit.INSTANCE;
        });
    }
    
    /**
     * The port opened, or not: the window already shown (a launch by hand, through the scheduled
     * task) says it now; else it is shown, unless the server was started hidden. Before a
     * warning, which stays above it.
     */
    private static void startDone() {
        mStarting = false;
        if (mShowAtStart) {
            mShowAtStart = false;
            showMenu();
        } else {
            javax.swing.SwingUtilities.invokeLater(() -> mMenuFrame.refresh());
        }
    }

    /** The port has not been tried yet. */
    public static boolean isStarting() {
        return mStarting;
    }

    /** Opens the port. On the event thread once the server runs (accessibilityGiven). */
    private static void startListening() {
        boolgasoft.driss.pairing.ServerSecurity lSecurity;
        java.io.File lFolder = boolgasoft.driss.pairing.MachineIdentity.defaultFolder();
        try {
            // the machine's key, made at the first start, and the phones it accepts
            lSecurity = boolgasoft.driss.pairing.ServerSecurity.open(lFolder,
                    new boolgasoft.driss.ui.PairingCodeDialog());
        } catch (Exception e) {
            e.printStackTrace();
            startDone();
            StartupWarning.show(Texts.format("server.keyFailed", lFolder, e));
            return;
        }
        try {
            mServerConn = new ServerConnection(App.getPreferences().getInt("port"
                    , CommandConnection.DEFAULT_PORT), lSecurity,
                    boolgasoft.driss.server.ServerSession.platformOf(boolgasoft.driss.tools.Environnment.getOsFamily()));
            mServerConn.startAsync();
        } catch (IOException e) {
            e.printStackTrace();
            // the window says it too, but it may not be opened: no silent server
            startDone();
            StartupWarning.show(Texts.format("server.portFailed", mServerConn.getListeningPort()));
        }
    }

    /** Runs [pAction] once, on the event thread, after [pDelayMs]. */
    private static void once(int pDelayMs, Runnable pAction) {
        javax.swing.Timer lTimer = new javax.swing.Timer(pDelayMs, e -> pAction.run());
        lTimer.setRepeats(false);
        lTimer.start();
    }

    /** macOS: the Accessibility permission given, the port opened; the window says it. */
    private static void accessibilityGiven() {
        mWaitsForAccessibility = false;
        startListening();
        mMenuFrame.refresh();
    }

    /** macOS, DRISS.app: not listening yet, the Accessibility permission is missing. */
    public static boolean waitsForAccessibility() {
        return mWaitsForAccessibility;
    }

    public static String getName() {
        return "D.R.I.S.S.";
    }
    
    /** What the name stands for. */
    public static String getFullName() {
        return "Droid Remote Input Simulator System";
    }

    public static String getLongName() {
        return "D.R.I.S.S. Server";
    }

    /** Shows the window, its state read again. From any thread: the phone asks from its own. */
    public static void showMenu() {
        if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
            javax.swing.SwingUtilities.invokeLater(App::showMenu);
            return;
        }
        mMenuFrame.refresh();
        boolean lLinux = boolgasoft.driss.tools.Environnment.getOsFamily() == boolgasoft.driss.tools.Environnment.OsFamily.LINUX;
        if (lLinux && !mMenuFrame.isVisible()) {
            // X11: hidden while minimized ("Hide" in the title bar), the window stayed minimized
            // for Java, and came back so, unseen, whatever asked it. Its native window let go,
            // a new one is made, in the normal state.
            mMenuFrame.dispose();
        }
        mMenuFrame.setState(Frame.NORMAL);
        mMenuFrame.setVisible(true);
        // macOS: an app of the menu bar (LSUIElement) is never the active app by itself, and
        // toFront() does not pass the active one: the window stayed behind it. Activate first.
        if (java.awt.Desktop.isDesktopSupported()
                && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.APP_REQUEST_FOREGROUND)) {
            java.awt.Desktop.getDesktop().requestForeground(true);
        }
        mMenuFrame.toFront();
        mMenuFrame.requestFocus();
        // Linux: GNOME keeps the window behind otherwise; once it is mapped
        if (lLinux) {
            once(150, () -> boolgasoft.driss.tools.X11Activation.activate(mMenuFrame));
        }
    }

    public static void hideMenu() {
        mMenuFrame.setVisible(false);
    }
    
    public static boolean isMenuVisible() {
        return mMenuFrame.isVisible();
    }

    public static Preferences getPreferences() {
        return mPreferences;
    }

    public static void notifyProtocolProblem() {
        if (mTrayIcon != null) {
            mTrayIcon.notifyProtocolProblem();
        }
    }

    public static void notifyConnection(CommandConnection connectionCommand) {
        if (mTrayIcon != null) {
            mTrayIcon.notifyConnection(connectionCommand);
        }
    }

    public static InputSimulator getInputSimulator() {
        return mInpuSimulator;
    }

    public static ServerConnection getServerConn() {
        return mServerConn;
    }

    public static void exit() {
        // whatever fails while closing, the process ends: a server without window nor
        // icon, still running, could not be quit any more
        try {
            if (mTrayIcon != null) {
                mTrayIcon.close();
                mTrayIcon = null;
            }

            if (mServerConn != null) {
                mServerConn.close();
                mServerConn = null;
            }
        } catch (RuntimeException e) {
            e.printStackTrace();
        } finally {
            System.exit(0);
        }
    }

    public static void main(String[] args) {
        // TLS 1.2 (Android 6 to 9): no renegotiation asked by a client. Read when TLS starts:
        // set before anything uses it (the update check too)
        System.setProperty("jdk.tls.rejectClientInitiatedRenegotiation", "true");
        // macOS: a background server, in the menu bar only, as in the notification area of
        // the other systems; without this, the Dock shows Java's generic icon, which does
        // nothing. Read when AWT starts: set before anything touches it.
        if (System.getProperty("os.name", "").startsWith("Mac")) {
            System.setProperty("apple.awt.UIElement", "true");
        }
        // the Linux installer checks that a new version starts before it keeps it: prints the
        // version and ends, without touching the display
        if (args.length == 1 && args[0].equals("--version")) {
            System.out.println(VERSION.getRelease() + "." + VERSION.getBuild());
            System.exit(0);
        }
        // the installed program, in the scheduled task "DRISS update" (Windows) or the service
        // driss-update (Linux, as root): installs the update the server downloaded, then ends;
        // not a server
        if (args.length == 1 && args[0].equals("--update")) {
            boolgasoft.driss.update.Updater.run();
        }
        // recovery when no paired phone is left (lost, reset): forgets them all, pairing opens
        // again for the first phone; typed in a terminal or through ssh, as the account that
        // runs the server (or an administrator, for the folder of the installers)
        if (args.length == 1 && args[0].equals("--reset-pairings")) {
            System.exit(boolgasoft.driss.pairing.ResetPairings.run());
        }
        if (args.length == 1 && args[0].equals(SHOW)) {
            System.exit(SingleInstance.showExisting(SHOW_WAIT_MS) ? 0 : 1);
        }
        boolean lHidden = java.util.Arrays.asList(args).contains(HIDDEN);
        // macOS: started by the version this one replaced, which may still hold the lock
        if (args.length == 2 && args[0].equals(boolgasoft.driss.update.MacUpdate.AFTER_UPDATE)) {
            boolgasoft.driss.update.MacUpdate.afterUpdate(args[1]);
        }
        // macOS: DRISS.app opened where it was downloaded, from macOS's read-only copy: it must
        // be moved into Applications first; nothing is set up from there
        if (boolgasoft.driss.tools.MacSetup.isTranslocated()) {
            System.out.println("macOS: started from a translocated copy ("
                    + boolgasoft.driss.tools.MacSetup.appLauncher() + "), not set up");
            ServerParams.installLook();
            Texts.installDefaults();
            StartupWarning.show(Texts.get("server.macTranslocated"), 0);
            System.exit(0);
        }
        // one server per user, checked before the log and the input device are touched: a
        // second one says so and stops (autostart, then a launch by hand); after 10 s
        // without a click too, in case nobody is there to read it
        // macOS, DRISS.app: the server of the zip, started with the session, stopped first (it
        // holds the same lock), and its LaunchAgent removed
        boolean lOldServer = boolgasoft.driss.tools.MacSetup.removeOldServer();
        // Windows, launched by hand: the task of the installer gives it the rights chosen there.
        // Never with --hidden: that is the task itself.
        if (!lHidden && !SingleInstance.isRunning() && boolgasoft.driss.tools.ScheduledStart.startElevated()) {
            System.exit(0);
        }
        boolean lAlone = SingleInstance.acquire();
        // the server just stopped may hold the lock a moment more; and a launch by hand holds it
        // the time of a look (isRunning), which must not stop the server the task starts
        int lTries = lOldServer ? 20 : lHidden ? 4 : 0;
        for (int i = 0; !lAlone && i < lTries; i++) {
            try {
                Thread.sleep(250);
            } catch (InterruptedException e) {
                break;
            }
            lAlone = SingleInstance.acquire();
        }
        if (!lAlone && lHidden) {
            // nobody asked for a window
            System.exit(0);
        }
        if (!lAlone) {
            // launched again: the way back to its window, without an icon too (GNOME)
            if (SingleInstance.showExisting()) {
                System.exit(0);
            }
            ServerParams.installLook();
            Texts.installDefaults();
            StartupWarning.show(Texts.get("server.alreadyRunning"), 10_000);
            System.exit(0);
        }

        // first: nothing printed at startup is lost
        LogFile.install();

        try {
            App.init(lHidden);
        } catch (Exception e) {
            e.printStackTrace();
            System.exit(0);
        }
        
        //System.out.println(System.getenv("APPDATA"));
        
        
        //System.out.println("App path = " + App.getPath());
        //System.getProperties().list(System.out);
        
        
        
    }
}
