package boolgasoft.driss.ui;

import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.PointerInfo;
import java.awt.Window;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

import boolgasoft.driss.App;
import boolgasoft.driss.protocol.AuthenticationCommand;
import boolgasoft.driss.protocol.AuthenticationCommandResponse;
import boolgasoft.driss.protocol.JvmStreams;
import boolgasoft.driss.protocol.KeyboardCommand;
import boolgasoft.driss.protocol.MouseButtonCommand;
import boolgasoft.driss.protocol.MouseMoveCommand;
import boolgasoft.driss.protocol.MouseWheelCommand;
import boolgasoft.driss.protocol.ProgramVersion;
import boolgasoft.driss.tools.Environnment;
import boolgasoft.driss.tools.Environnment.OsFamily;

/**
 * The check of special keys, modifiers and mouse, the last phase of the keyboard check
 * (KeyboardCheckDlg). It was a separate program (the harness), to copy and launch on each
 * machine; here it comes with the server.
 *
 * End to end: the test connects to THIS server over the network (127.0.0.1), like a
 * phone, and sends its commands through the protocol; what arrives is read in the
 * keyboard check's text area. The server takes several clients at once: the phone that
 * opened the window may stay connected -- but must not be touched during the check.
 *
 * Keys the desktop is known to take (Super under GNOME, F11 under macOS...) are reported
 * as "taken by the system", not as failures: a user must not conclude that DRISS fails.
 */
final class SelfTest {

    /** Time left to the window for an injected key or click to arrive, in ms. */
    private static final int SETTLE_MS = 300;

    /** One probe: a command, and what must arrive in the window. */
    private static final class Probe {
        final String name;
        final int modifiers;
        final int code;
        final int expectedKeyCode;

        Probe(String pName, int pModifiers, int pCode, int pExpectedKeyCode) {
            name = pName;
            modifiers = pModifiers;
            code = pCode;
            expectedKeyCode = pExpectedKeyCode;
        }
    }

    private static Probe[] keyProbes() {
        int ctrl = KeyboardCommand.MOD_CTRL;
        int alt = KeyboardCommand.MOD_ALT;
        int meta = KeyboardCommand.MOD_META;
        int shift = KeyboardCommand.MOD_SHIFT;
        return new Probe[] {
            new Probe("Tab", 0, KeyboardCommand.TAB, KeyEvent.VK_TAB),
            new Probe("Enter", 0, KeyboardCommand.ENTER, KeyEvent.VK_ENTER),
            new Probe("Left", 0, KeyboardCommand.LEFT, KeyEvent.VK_LEFT),
            new Probe("Up", 0, KeyboardCommand.UP, KeyEvent.VK_UP),
            new Probe("Right", 0, KeyboardCommand.RIGHT, KeyEvent.VK_RIGHT),
            new Probe("Down", 0, KeyboardCommand.DOWN, KeyEvent.VK_DOWN),
            new Probe("Esc", 0, KeyboardCommand.ESC, KeyEvent.VK_ESCAPE),
            new Probe("Insert", 0, KeyboardCommand.INSERT, KeyEvent.VK_INSERT),
            new Probe("Delete", 0, KeyboardCommand.DELETE, KeyEvent.VK_DELETE),
            new Probe("Home", 0, KeyboardCommand.HOME, KeyEvent.VK_HOME),
            new Probe("End", 0, KeyboardCommand.END, KeyEvent.VK_END),
            new Probe("Page Up", 0, KeyboardCommand.PAGE_UP, KeyEvent.VK_PAGE_UP),
            new Probe("Page Down", 0, KeyboardCommand.PAGE_DOWN, KeyEvent.VK_PAGE_DOWN),
            new Probe("F1", 0, KeyboardCommand.F1, KeyEvent.VK_F1),
            new Probe("F2", 0, KeyboardCommand.F2, KeyEvent.VK_F2),
            new Probe("F3", 0, KeyboardCommand.F3, KeyEvent.VK_F3),
            new Probe("F4", 0, KeyboardCommand.F4, KeyEvent.VK_F4),
            new Probe("F5", 0, KeyboardCommand.F5, KeyEvent.VK_F5),
            new Probe("F6", 0, KeyboardCommand.F6, KeyEvent.VK_F6),
            new Probe("F7", 0, KeyboardCommand.F7, KeyEvent.VK_F7),
            new Probe("F8", 0, KeyboardCommand.F8, KeyEvent.VK_F8),
            new Probe("F9", 0, KeyboardCommand.F9, KeyEvent.VK_F9),
            new Probe("F10", 0, KeyboardCommand.F10, KeyEvent.VK_F10),
            // F11 and F12: under uinput, KEY_F11 = 87 and KEY_F12 = 88 do not follow
            // KEY_F1..KEY_F10 = 59..68 -- an arithmetic mapping would fail here.
            new Probe("F11", 0, KeyboardCommand.F11, KeyEvent.VK_F11),
            new Probe("F12", 0, KeyboardCommand.F12, KeyEvent.VK_F12),
            // Combinations: each modifier must arrive BEFORE the key. No Alt + F4 (closes
            // the window), no Ctrl + Alt + Fn (switches the Linux virtual console).
            new Probe("Ctrl + F5", ctrl, KeyboardCommand.F5, KeyEvent.VK_F5),
            new Probe("Alt + Home", alt, KeyboardCommand.HOME, KeyEvent.VK_HOME),
            new Probe("Ctrl + Alt + End", ctrl | alt, KeyboardCommand.END, KeyEvent.VK_END),
            new Probe("Meta + F12", meta, KeyboardCommand.F12, KeyEvent.VK_F12),
            new Probe("Shift + Home", shift, KeyboardCommand.HOME, KeyEvent.VK_HOME),
            new Probe("Shift + Tab", shift, KeyboardCommand.TAB, KeyEvent.VK_TAB),
            new Probe("Ctrl + Shift + End", ctrl | shift, KeyboardCommand.END, KeyEvent.VK_END),
            // Modifier alone (no key). Not Alt nor Meta alone: menu bar, Start menu.
            new Probe("Ctrl alone", ctrl, KeyboardCommand.NO_KEY, KeyEvent.VK_CONTROL),
        };
    }

    /**
     * Probes the desktop of this machine is known to take before any window: reported as
     * "taken by the system" when they fail, as a success when they pass.
     */
    private static List<String> knownInterceptions() {
        List<String> lNames = new ArrayList<>();
        if (Environnment.getOsFamily() == OsFamily.MACINTOSH) {
            lNames.add("F11");       // "Show desktop"
            lNames.add("Insert");    // no Insert key on a Mac
        }
        String lDesktop = System.getenv("XDG_CURRENT_DESKTOP");
        lDesktop = (lDesktop == null) ? "" : lDesktop.toUpperCase(Locale.ROOT);
        if (lDesktop.contains("GNOME")) {
            lNames.add("Meta + F12");          // Super kept for the Activities overview
        }
        if (lDesktop.contains("LXDE")) {
            lNames.add("Ctrl + Alt + End");    // shutdown menu
            lNames.add("Meta + F12");          // Super opens the main menu
        }
        return lNames;
    }

    /** The outcome of a check. */
    static final class Result {
        int passed;
        int intercepted;
        int failed;
        /** Probes left out: the test stopped, its window could not get the focus back. */
        int notRun;
        final List<String> lines = new ArrayList<>();

        String summary() {
            return passed + " passed, " + intercepted + " taken by the system, " + failed + " failed"
                    + ((notRun > 0) ? ", " + notRun + " not run" : "");
        }
    }

    private final JTextArea mTarget;
    private final List<Integer> mKeys = Collections.synchronizedList(new ArrayList<>());
    private final List<String> mMouse = Collections.synchronizedList(new ArrayList<>());
    /** To the server, for the witness key of keepFocus. */
    private DataOutputStream mOut;

    SelfTest(JTextArea pTarget) {
        mTarget = pTarget;
    }

    /** How many probes there are, for a progress bar. */
    static int probeCount() {
        return keyProbes().length + 4;
    }

    /**
     * Runs the check. Blocking: to call from a worker thread.
     *
     * @param pProgress called with the number of probes done
     * @param pCancelled true once the user stopped the job
     */
    Result run(IntConsumer pProgress, BooleanSupplier pCancelled) throws Exception {
        Result lResult = new Result();
        List<String> lIntercepted = knownInterceptions();
        log("==== keys and mouse check ====");

        KeyListener lKeyListener = new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                mKeys.add(e.getKeyCode());
                e.consume();
            }
            @Override
            public void keyTyped(KeyEvent e) {
                e.consume();    // Enter, Tab... must not change the text area
            }
        };
        MouseAdapter lMouseListener = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                mMouse.add("press:" + e.getClickCount() + ":" + e.isControlDown());
            }
            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                mMouse.add("wheel:" + e.isControlDown());
                e.consume();
            }
        };
        PointerInfo lPointerInfo = MouseInfo.getPointerInfo();
        Point lPointer = (lPointerInfo == null) ? null : lPointerInfo.getLocation();

        SwingUtilities.invokeAndWait(() -> {
            mTarget.setText("");
            mTarget.setFocusTraversalKeysEnabled(false);    // or Swing eats Tab
            mTarget.addKeyListener(lKeyListener);
            mTarget.addMouseListener(lMouseListener);
            mTarget.addMouseWheelListener(lMouseListener);
            mTarget.requestFocus();
        });

        // through TLS, as a phone, with the server's own key: the one key a server always knows
        boolgasoft.driss.pairing.MachineIdentity lIdentity = App.getServerConn().getSecurity().getIdentity();
        try (Socket lSocket = boolgasoft.driss.security.TlsConnection.connect("127.0.0.1",
                App.getServerConn().getLocalPort(), lIdentity.getKeyManager(), lIdentity.getPublicKey(),
                lIdentity.getFingerprint(), 5000).getSocket()) {
            lSocket.setTcpNoDelay(true);
            DataOutputStream lOut = new DataOutputStream(lSocket.getOutputStream());
            mOut = lOut;
            DataInputStream lIn = new DataInputStream(lSocket.getInputStream());

            // Handshake, as a client speaking exactly this server's protocol.
            int lProtocol = App.VERSION.getProtocolMax();
            JvmStreams.write(new AuthenticationCommand(new ProgramVersion(App.VERSION.getRelease(),
                    App.VERSION.getBuild(), lProtocol, lProtocol), ""), lOut);
            lOut.flush();
            lIn.readByte();     // command type
            AuthenticationCommandResponse lResponse = AuthenticationCommandResponse.parse(JvmStreams.reader(lIn));
            if (!lResponse.isAuthenticated()) {
                throw new IOException("the check could not connect to this server (status "
                        + lResponse.getStatus() + ")");
            }
            log("Server " + App.VERSION + ", protocol " + lResponse.getProtocol() + ", "
                    + AuthenticationCommandResponse.platformName(lResponse.getPlatform()) + ".");
            startDrain(lIn);

            // The probes the desktop is known to take come last, after the mouse: what they
            // open (LXDE shutdown box, macOS "Show desktop") would take the next ones.
            List<Probe> lLast = new ArrayList<>();
            int lDone = 0;
            for (Probe lProbe : keyProbes()) {
                if (pCancelled.getAsBoolean()) {
                    return lResult;
                }
                if (lIntercepted.contains(lProbe.name)) {
                    lLast.add(lProbe);
                    continue;
                }
                boolean lPassed = keyProbe(lProbe, lOut, lResult, false);
                pProgress.accept(++lDone);
                if (!keepFocus(lProbe.name, lOut, lResult, !lPassed || lProbe.modifiers != 0)) {
                    return lResult;
                }
            }

            // Mouse probes: the pointer is put over the text area first.
            Point lCorner = mTarget.getLocationOnScreen();
            Point lCentre = new Point(lCorner.x + mTarget.getWidth() / 2, lCorner.y + mTarget.getHeight() / 2);
            if (!bringPointer(lCentre, Math.min(mTarget.getWidth(), mTarget.getHeight()) / 4)) {
                log("the pointer could not be brought over the test area: the mouse probes may fail");
            }
            Thread.sleep(SETTLE_MS);
            Object[][] lMouseProbes = {
                { "Click", 0, "press:1:false" },
                { "Ctrl + click", KeyboardCommand.MOD_CTRL, "press:1:true" },
                { "Ctrl + double click", KeyboardCommand.MOD_CTRL, "press:2:true" },
                { "Ctrl + wheel", KeyboardCommand.MOD_CTRL, "wheel:true" },
            };
            for (Object[] lProbe : lMouseProbes) {
                if (pCancelled.getAsBoolean()) {
                    return lResult;
                }
                String lName = (String) lProbe[0];
                int lModifiers = (Integer) lProbe[1];
                mMouse.clear();
                if (lName.endsWith("wheel")) {
                    JvmStreams.write(new MouseWheelCommand((byte) 1, lModifiers), lOut);
                } else {
                    JvmStreams.write(new MouseButtonCommand(MouseButtonCommand.BUTTON_LEFT,
                            lName.endsWith("double click") ? MouseButtonCommand.STATE_DBLCLICK
                                                           : MouseButtonCommand.STATE_CLICK,
                            lModifiers), lOut);
                }
                lOut.flush();
                Thread.sleep(SETTLE_MS * 2);
                List<String> lSeen;
                synchronized (mMouse) {
                    lSeen = new ArrayList<>(mMouse);
                }
                boolean lPassed = lSeen.contains((String) lProbe[2]);
                if (lPassed) {
                    pass(lResult, lName);
                } else {
                    report(lResult, lName, lSeen.isEmpty() ? "nothing received" : "received " + lSeen,
                            false);
                }
                pProgress.accept(++lDone);
                if (!keepFocus(lName, lOut, lResult, !lPassed)) {
                    return lResult;
                }
            }

            for (Probe lProbe : lLast) {
                if (pCancelled.getAsBoolean()) {
                    return lResult;
                }
                boolean lPassed = keyProbe(lProbe, lOut, lResult, true);
                if (!lPassed) {
                    undoInterception(lProbe, lOut);
                }
                pProgress.accept(++lDone);
                // what the desktop opens may take a moment to show (the LXDE shutdown box)
                Thread.sleep(SETTLE_MS * 3);
                if (!keepFocus(lProbe.name, lOut, lResult, true)) {
                    return lResult;
                }
            }
            return lResult;
        } finally {
            if (lPointer != null) {
                bringPointer(lPointer, 2);    // the pointer back where it was
            }
            SwingUtilities.invokeLater(() -> {
                mTarget.removeKeyListener(lKeyListener);
                mTarget.removeMouseListener(lMouseListener);
                mTarget.removeMouseWheelListener(lMouseListener);
                mTarget.setFocusTraversalKeysEnabled(true);
            });
            log("==== end of keys and mouse check: " + lResult.summary() + " ====");
        }
    }

    /** One key probe: sends it, reads what the text area got, reports. True if it passed. */
    private boolean keyProbe(Probe pProbe, DataOutputStream pOut, Result pResult, boolean pIntercepted)
            throws Exception {
        focusTarget();
        mKeys.clear();
        JvmStreams.write(new KeyboardCommand(pProbe.modifiers, pProbe.code), pOut);
        pOut.flush();
        Thread.sleep(SETTLE_MS);
        List<Integer> lKeys;
        synchronized (mKeys) {
            lKeys = new ArrayList<>(mKeys);
        }
        String lMissing = missingModifiers(pProbe, lKeys);
        if (lKeys.contains(pProbe.expectedKeyCode) && lMissing.isEmpty()) {
            pass(pResult, pProbe.name);
            return true;
        }
        String lDetail = lKeys.isEmpty() ? "nothing received"
                : lKeys.contains(pProbe.expectedKeyCode) ? "key received WITHOUT " + lMissing
                : "received " + describe(lKeys);
        report(pResult, pProbe.name, lDetail, pIntercepted);
        return false;
    }

    /**
     * Puts the desktop back as it was after a probe it took, when the focus check cannot
     * see it: macOS F11 ("Show desktop") moves the windows aside but leaves the focus --
     * the keys still arrive, the clicks land on the desktop. The same key again undoes it.
     */
    private void undoInterception(Probe pProbe, DataOutputStream pOut) throws Exception {
        if ((Environnment.getOsFamily() == OsFamily.MACINTOSH) && pProbe.name.equals("F11")) {
            JvmStreams.write(new KeyboardCommand(pProbe.modifiers, pProbe.code), pOut);
            pOut.flush();
            Thread.sleep(SETTLE_MS);
        }
    }

    /** Esc sent at most this many times to close what a probe opened. */
    private static final int ESC_TRIES = 4;

    /**
     * After a probe: the test area must still receive the keys. A probe the desktop takes
     * can open something that takes them (LXDE shutdown box, LXDE menu on Super, GNOME
     * Activities, Windows Start menu...), and every next probe would land there -- a
     * cascade of false failures. A box takes the focus, which is seen; a menu grabs the
     * keyboard and leaves the focus, which is not: so after a suspect probe (failed, or a
     * combination), a witness key (Ctrl alone) must arrive too. If not: Esc, up to
     * ESC_TRIES times (one may not be enough), then the window back in front. False if
     * the keys do not come back: the test stops, the rest counted as not run.
     */
    private boolean keepFocus(String pAfter, DataOutputStream pOut, Result pResult, boolean pSuspect)
            throws Exception {
        if (receivesKeys(pSuspect)) {
            return true;
        }
        log("  after " + pAfter + ": the test area no longer receives the keys, something opened;"
                + " Esc sent");
        for (int lTry = 0; lTry < ESC_TRIES; lTry++) {
            JvmStreams.write(new KeyboardCommand(0, KeyboardCommand.ESC), pOut);
            pOut.flush();
            Thread.sleep(SETTLE_MS);
            if (receivesKeys(true)) {
                log("  keys back");
                return true;
            }
        }
        SwingUtilities.invokeAndWait(() -> {
            Window lWindow = SwingUtilities.getWindowAncestor(mTarget);
            if (lWindow != null) {
                lWindow.toFront();
            }
            mTarget.requestFocus();
        });
        Thread.sleep(SETTLE_MS);
        if (receivesKeys(true)) {
            log("  keys back");
            return true;
        }
        pResult.notRun = probeCount() - pResult.passed - pResult.intercepted - pResult.failed;
        String lLine = "  STOPPED after " + pAfter + ": it opened something that keeps the keys; "
                + pResult.notRun + " probe(s) not run";
        pResult.lines.add(lLine);
        log(lLine);
        return false;
    }

    /** The window has the focus and, if asked, the witness key (Ctrl alone) arrives. */
    private boolean receivesKeys(boolean pWithWitness) throws Exception {
        if (!windowFocused()) {
            return false;
        }
        if (!pWithWitness) {
            return true;
        }
        mKeys.clear();
        JvmStreams.write(new KeyboardCommand(KeyboardCommand.MOD_CTRL, KeyboardCommand.NO_KEY), mOut);
        mOut.flush();
        Thread.sleep(SETTLE_MS);
        synchronized (mKeys) {
            return mKeys.contains(KeyEvent.VK_CONTROL);
        }
    }

    /** True if the window of the text area is the focused one. */
    private boolean windowFocused() throws Exception {
        boolean[] lFocused = new boolean[1];
        SwingUtilities.invokeAndWait(() -> {
            Window lWindow = SwingUtilities.getWindowAncestor(mTarget);
            lFocused[0] = (lWindow != null) && lWindow.isFocused();
        });
        return lFocused[0];
    }

    private void focusTarget() throws Exception {
        if (!mTarget.isFocusOwner()) {
            SwingUtilities.invokeAndWait(mTarget::requestFocus);
            Thread.sleep(SETTLE_MS);
        }
    }

    private void pass(Result pResult, String pName) {
        pResult.passed++;
        log("  OK      " + pName);
    }

    private void report(Result pResult, String pName, String pDetail, boolean pIntercepted) {
        String lLine;
        if (pIntercepted) {
            pResult.intercepted++;
            lLine = "  SYSTEM  " + pName + " -- taken by the system (normal here): " + pDetail;
        } else {
            pResult.failed++;
            lLine = "  FAILED  " + pName + " -- " + pDetail;
        }
        pResult.lines.add(lLine);
        log(lLine);
    }

    /** The modifiers of a probe that did not arrive before its key, by name. */
    /** Steps at most to bring the pointer where wanted. */
    private static final int POINTER_STEPS = 30;

    /**
     * Brings the pointer within pTolerance of pTarget with DRISS's own mouse (closed loop:
     * read the position, move half of the way, read again) -- no java.awt.Robot, and it holds
     * whatever the OS acceleration or the screen scaling. Half of the way: the acceleration
     * never overshoots far. True if reached.
     */
    private static boolean bringPointer(Point pTarget, int pTolerance) throws InterruptedException {
        for (int i = 0; i < POINTER_STEPS; i++) {
            PointerInfo lInfo = MouseInfo.getPointerInfo();
            if (lInfo == null) {
                return false;
            }
            Point lNow = lInfo.getLocation();
            int lDx = pTarget.x - lNow.x;
            int lDy = pTarget.y - lNow.y;
            if ((Math.abs(lDx) <= pTolerance) && (Math.abs(lDy) <= pTolerance)) {
                return true;
            }
            App.getInputSimulator().mouseMove(new MouseMoveCommand(halfWay(lDx), halfWay(lDy)));
            Thread.sleep(30);
        }
        return false;
    }

    private static int halfWay(int pDistance) {
        int lHalf = pDistance / 2;
        return (lHalf != 0) ? lHalf : Integer.signum(pDistance);
    }

    private static String missingModifiers(Probe pProbe, List<Integer> pKeys) {
        int lTarget = pKeys.indexOf(pProbe.expectedKeyCode);
        if (lTarget < 0) {
            lTarget = pKeys.size() - 1;
        }
        String[] lNames = { "Ctrl", "Alt", "Meta", "Shift" };
        int[] lFlags = { KeyboardCommand.MOD_CTRL, KeyboardCommand.MOD_ALT, KeyboardCommand.MOD_META,
                         KeyboardCommand.MOD_SHIFT };
        StringBuilder lMissing = new StringBuilder();
        for (int lIdx = 0; lIdx < lFlags.length; lIdx++) {
            if ((pProbe.modifiers & lFlags[lIdx]) == 0) {
                continue;
            }
            boolean lFound = false;
            for (int lKey = 0; lKey <= lTarget; lKey++) {
                lFound |= isModifierKey(lFlags[lIdx], pKeys.get(lKey));
            }
            if (!lFound) {
                lMissing.append(lMissing.length() > 0 ? ", " : "").append(lNames[lIdx]);
            }
        }
        return lMissing.toString();
    }

    private static boolean isModifierKey(int pModifier, int pKeyCode) {
        switch (pModifier) {
            case KeyboardCommand.MOD_CTRL:
                return pKeyCode == KeyEvent.VK_CONTROL;
            case KeyboardCommand.MOD_ALT:
                return pKeyCode == KeyEvent.VK_ALT;
            case KeyboardCommand.MOD_META:
                return pKeyCode == KeyEvent.VK_WINDOWS || pKeyCode == KeyEvent.VK_META;
            case KeyboardCommand.MOD_SHIFT:
                return pKeyCode == KeyEvent.VK_SHIFT;
            default:
                return false;
        }
    }

    private static String describe(List<Integer> pKeys) {
        StringBuilder lText = new StringBuilder();
        for (Integer lKey : pKeys) {
            lText.append(lText.length() > 0 ? ", " : "").append(KeyEvent.getKeyText(lKey));
        }
        return lText.toString();
    }

    /** Whatever the server sends back (charset, keyboard status) is read and ignored. */
    private static void startDrain(DataInputStream pIn) {
        Thread lThread = new Thread(() -> {
            try {
                while (pIn.read() != -1) {
                    // nothing to do
                }
            } catch (IOException e) {
                // connection closed: normal end
            }
        });
        lThread.setDaemon(true);
        lThread.start();
    }

    /** Into the server log (see LogFile). */
    private static void log(String pLine) {
        System.out.println(pLine);
    }
}
