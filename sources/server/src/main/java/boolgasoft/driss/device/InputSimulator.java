package boolgasoft.driss.device;

import boolgasoft.driss.App;
import boolgasoft.driss.protocol.CharsetCommand;
import boolgasoft.driss.protocol.KeyboardCommand;
import boolgasoft.driss.protocol.MouseButtonCommand;
import boolgasoft.driss.protocol.MouseMoveCommand;
import boolgasoft.driss.protocol.MouseWheelCommand;
import boolgasoft.driss.tools.Environnment;
import boolgasoft.driss.tools.Environnment.OsFamily;
import boolgasoft.driss.device.uinput.UInputEventCode;
import boolgasoft.driss.device.uinput.UInputVirtualMouseKeyboardDevice;

import java.io.IOException;

/**
 * Keyboard and mouse of the server, one backend per system, all through JNA and all
 * speaking evdev codes (physical key positions): uinput under Linux, SendInput scancodes
 * under Windows, Quartz events under macOS. Keyboard maps and sentinels are thus the same on
 * the three systems.
 *
 * Commands run ONE AT A TIME (the input methods are synchronized): each client has its own
 * thread, and two clients typing at once -- two phones, or the integrated check, a client
 * itself, beside the phone -- would interleave their key sequences: one's Shift on the
 * other's letter, a modifier left down.
 *
 * No java.awt.Robot any more, not even as a fallback: one path per system, tested. Without
 * its backend (JNA missing, /dev/uinput not writable), the server says so clearly in the log
 * and types nothing.
 */
public class InputSimulator {

    /** Linux. */
    private UInputVirtualMouseKeyboardDevice mUInputRobot = null;

    /** Windows: keyboard by scancodes, mouse by relative moves (SendInput). */
    private WinScanCodeKeyboard mWinKeyboard = null;
    private WinSendInputMouse mWinMouse = null;

    /** macOS: Quartz events. */
    private MacKeyboard mMacKeyboard = null;
    private MacMouse mMacMouse = null;

    /** The active layout: read at each keystroke, while a client is connected. */
    private final LayoutDetector mDetector = LayoutDetector.create();

    /** The keyboard map of each layout, computed, then kept. */
    private final LayoutTables mTables = new LayoutTables();

    /**
     * Grows each time a new keyboard map is taken into account: a client compares it with
     * the one of the last character list it got, to know that it must ask again.
     */
    private volatile int mKeybMapGeneration = 1;

    /**
     * Unicode fallback for a character missing from the keyboard map (Ctrl+Shift+U + hex
     * under Linux, Alt + code under Windows, none under macOS). DISABLED: tried, it does not
     * work in every program, and a character typed wrong is worse than nothing. The code
     * stays: this may become a server setting one day.
     */
    private static final boolean UNICODE_FALLBACK_ENABLED = false;

    /** Nothing to type with: said once, not at each key. */
    private boolean mNoBackendReported;

    private static InputSimulator mInputSimulator = null;

    private InputSimulator() {
        //noop
    }

    public static InputSimulator create() throws IOException {
        if (mInputSimulator != null) {
            return mInputSimulator;
        }


        mInputSimulator = new InputSimulator();

        switch (Environnment.getOsFamily()) {
            case LINUX:
                try {
                    mInputSimulator.mUInputRobot = new UInputVirtualMouseKeyboardDevice(
                            App.getName() + " Virtual Device");
                    mInputSimulator.mUInputRobot.setAzerty(true);
                    mInputSimulator.mUInputRobot.setUnicodeInputMethod(
                            UInputVirtualMouseKeyboardDevice.UnicodeInputMethod.CTRL_SHIFT_U_HEX_RELEASE_SHIFT);
                    System.out.println("keyboard and mouse : uinput (JNA)");
                } catch (IOException e) {
                    // Typically the rights on /dev/uinput: one clear line, not a stack trace.
                    mInputSimulator.mUInputRobot = null;
                    System.out.println("ERROR: keyboard and mouse NOT available, /dev/uinput cannot be"
                            + " opened (" + e.getMessage() + "). Give the right once, then log in again:"
                            + " echo 'KERNEL==\"uinput\", GROUP=\"uinput\", MODE=\"0660\","
                            + " OPTIONS+=\"static_node=uinput\"' | sudo tee /etc/udev/rules.d/99-uinput.rules"
                            + " && sudo groupadd -f uinput && sudo usermod -aG uinput \"$USER\""
                            + " (see https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/blob/main/docs/install-linux.md)");
                } catch (Throwable e) {
                    mInputSimulator.mUInputRobot = null;
                    reportJnaMissing(e);
                }
                break;
            case WINDOWS:
                try {
                    mInputSimulator.mWinKeyboard = new WinScanCodeKeyboard();
                    mInputSimulator.mWinMouse = new WinSendInputMouse();
                    System.out.println("keyboard and mouse : SendInput (scancodes)");
                } catch (Throwable e) {
                    mInputSimulator.mWinKeyboard = null;
                    mInputSimulator.mWinMouse = null;
                    reportJnaMissing(e);
                }
                break;
            case MACINTOSH:
                try {
                    mInputSimulator.mMacKeyboard = new MacKeyboard();
                    mInputSimulator.mMacMouse = new MacMouse();
                    System.out.println("keyboard and mouse : Quartz events (JNA)");
                } catch (Throwable e) {
                    mInputSimulator.mMacKeyboard = null;
                    mInputSimulator.mMacMouse = null;
                    reportJnaMissing(e);
                }
                break;
            default:
                System.out.println("ERROR: keyboard and mouse NOT available on this system ("
                        + Environnment.getOsName() + ")");
        }

        return mInputSimulator;
    }

    /** A client has connected (authenticated): the layout is watched while there is one. */
    public void clientConnected() {
        mDetector.clientConnected();
    }

    public void clientDisconnected() {
        mDetector.clientDisconnected();
    }

    /**
     * The map of the active layout, detected now; the last one if the layout is
     * unknown. The generation grows when the map changes: the client is told at the next
     * keystroke, and asks the new character list.
     */
    private KeyboardMap activeMap() {
        // its own lock, NOT the input one: under macOS, reading the layout goes through the
        // main thread (up to seconds when busy) -- it must never hold back the keys of
        // another client, or of the keyboard check
        synchronized (mMapLock) {
            String lBefore = mTables.currentKey();
            KeyboardMap lMap = mTables.forActive(mDetector.current());
            if (!java.util.Objects.equals(lBefore, mTables.currentKey())) {
                mKeybMapGeneration++;
            }
            return lMap;
        }
    }

    private final Object mMapLock = new Object();

    /** Reads the active layout again, without typing: the generation grows if it changed. */
    public void refreshLayout() {
        activeMap();
    }

    /**
     * The active layout, for the keyboard check: null if unknown, in hangul mode, or with an
     * IME mode not known yet (it may be hangul) -- the keys typed would be composed.
     */
    public String activeLayoutId() {
        LayoutDetector.Active lActive = mDetector.current();
        return ((lActive.id == null) || lActive.hangul || lActive.modeUnknown) ? null : lActive.id;
    }

    /** The active layout as the log names it, for the keyboard check to say why it refuses. */
    public String activeLayoutDescription() {
        return mDetector.current().describe();
    }

    /** As hasBackend(), without logging: used before any command. */
    private boolean hasBackendQuiet() {
        return (mUInputRobot != null) || (mWinKeyboard != null) || (mMacKeyboard != null);
    }

    private static void reportJnaMissing(Throwable pError) {
        System.out.println("ERROR: keyboard and mouse NOT available, JNA could not be loaded (" + pError
                + "). The jars lib/jna-*.jar must be next to driss.jar");
    }

    /** The keyboard map of the active layout, or null if none. */
    public KeyboardMap getKeyboardMap() {
        return activeMap();
    }

    public int getKeyboardMapGeneration() {
        return mKeybMapGeneration;
    }

    /** What the client is told of the active layout (protocol 6). */
    public static final class Typable {

        /** The characters this server can type now: those of the active layout's map. */
        public final int[] codePoints;

        /**
         * The key of each character (evdev, without its modifiers), 0 when it takes several
         * keys (a dead key and a letter): the client tells AZERTY from QWERTY by it.
         */
        public final int[] keys;

        /** The input method's mode: CharsetCommand.IME_NONE, IME_LATIN or IME_NATIVE. */
        public final byte imeMode;

        Typable(int[] pCodePoints, int[] pKeys, byte pImeMode) {
            codePoints = pCodePoints;
            keys = pKeys;
            imeMode = pImeMode;
        }
    }

    /** The active layout's characters, their keys, and its IME mode. */
    public Typable getTypable() {
        KeyboardMap lKeybMap = activeMap();
        LayoutDetector.Active lActive = mTables.currentActive();
        byte lImeMode = ((lActive == null) || !lActive.imeModes) ? CharsetCommand.IME_NONE
                : lActive.modeUnknown ? CharsetCommand.IME_UNKNOWN
                : lActive.hangul ? CharsetCommand.IME_NATIVE : CharsetCommand.IME_LATIN;
        if (lKeybMap == null) {
            return new Typable(new int[0], new int[0], lImeMode);
        }
        int[] lCodePoints = lKeybMap.keySet().stream().mapToInt(Integer::intValue).sorted().toArray();
        int[] lKeys = new int[lCodePoints.length];
        for (int i = 0; i < lCodePoints.length; i++) {
            lKeys[i] = baseKey(lKeybMap.get(lCodePoints[i]));
        }
        return new Typable(lCodePoints, lKeys, lImeMode);
    }

    /** The keys that only modify another one: they are not the key of a character. */
    private static boolean isModifier(int pKey) {
        return (pKey == UInputEventCode.KEY_LEFTSHIFT) || (pKey == UInputEventCode.KEY_RIGHTSHIFT)
                || (pKey == UInputEventCode.KEY_LEFTCTRL) || (pKey == UInputEventCode.KEY_RIGHTCTRL)
                || (pKey == UInputEventCode.KEY_LEFTALT) || (pKey == UInputEventCode.KEY_RIGHTALT)
                || (pKey == UInputEventCode.KEY_LEFTMETA) || (pKey == UInputEventCode.KEY_RIGHTMETA);
    }

    /** The one key of a sequence that is not a modifier, or 0 if there are several. */
    private static int baseKey(KeyboardActionSequence pSeq) {
        int lKey = 0;
        for (KeyboardAction lAction : pSeq) {
            if (isModifier(lAction.getCode()) || (lAction.getCode() == lKey)) {
                continue;
            }
            if (lKey != 0) {
                return 0;
            }
            lKey = lAction.getCode();
        }
        return lKey;
    }

    /** The fact only, never the character: the log must not hold what the user types. */
    private static void logNotTyped(KeyboardMap pMap) {
        // the layout, to tell a phone in another layout than the PC; never the character
        System.out.println("a character not in the keyboard map of "
                + ((pMap == null) ? "no layout" : pMap.getHeader(KeyboardMap.HEADER_LAYOUT)) + " was not typed");
    }

    public boolean isUInput() {
        return (mUInputRobot != null);
    }

    /** False when the system's backend could not start: nothing is typed or moved. */
    private boolean hasBackend() {
        boolean lHas = (mUInputRobot != null) || (mWinKeyboard != null) || (mMacKeyboard != null);
        if (!lHas && !mNoBackendReported) {
            mNoBackendReported = true;
            System.out.println("keyboard and mouse NOT available: commands ignored (see the error above)");
        }
        return lHas;
    }

    private void physicalDown(int pCode) {
        if (mWinKeyboard != null) {
            mWinKeyboard.keyDown(pCode);
        } else if (mMacKeyboard != null) {
            mMacKeyboard.keyDown(pCode);
        } else if (mUInputRobot != null) {
            mUInputRobot.keyDown(pCode);
        }
    }

    private void physicalUp(int pCode) {
        if (mWinKeyboard != null) {
            mWinKeyboard.keyUp(pCode);
        } else if (mMacKeyboard != null) {
            mMacKeyboard.keyUp(pCode);
        } else if (mUInputRobot != null) {
            mUInputRobot.keyUp(pCode);
        }
    }

    /** False under macOS: no Unicode fallback there. */
    private boolean physicalUnicode(int pCodePoint) {
        if (mWinKeyboard != null) {
            mWinKeyboard.keyPressUnicode(pCodePoint);
            return true;
        } else if (mUInputRobot != null) {
            mUInputRobot.keyPressUnicode(pCodePoint);
            return true;
        }
        return false;
    }

    public synchronized void mouseMove(MouseMoveCommand pCommand) {
        if (!hasBackend()) {
            return;
        }
        if (mWinMouse != null) {
            mWinMouse.move(pCommand.getX(), pCommand.getY());
        } else if (mMacMouse != null) {
            mMacMouse.move(pCommand.getX(), pCommand.getY());
        } else {
            mUInputRobot.mouseMove(pCommand.getX(), pCommand.getY());
        }
    }

    public synchronized void mouseButton(MouseButtonCommand pCommand) {
        if (!hasBackend()) {
            return;
        }
        // Modifiers (Ctrl + click...) on clicks and double clicks only: on DOWN / UP
        // (drag and drop) there would be no right moment to release them.
        byte lState = pCommand.getState();
        boolean lWithModifiers = (lState == MouseButtonCommand.STATE_CLICK)
                || (lState == MouseButtonCommand.STATE_DBLCLICK);
        int lModifiers = lWithModifiers ? pCommand.getModifiers() : 0;
        pressModifiers(lModifiers, true);
        try {
            mouseButtonAlone(pCommand);
            if (lModifiers != 0 && mUInputRobot != null) {
                pauseBeforeModifierRelease();
            }
        } finally {
            pressModifiers(lModifiers, false);
        }
    }

    /**
     * Presses (or releases, in reverse order) the modifiers of a mouse command -- the same
     * keys as around a keyboard command.
     */
    private void pressModifiers(int pModifiers, boolean pDown) {
        if (pModifiers == 0) {
            return;
        }
        int[][] lKeys = {
            { KeyboardCommand.MOD_CTRL, UInputEventCode.KEY_LEFTCTRL },
            { KeyboardCommand.MOD_ALT, UInputEventCode.KEY_LEFTALT },
            // Command on a Mac, the Windows key elsewhere (Super under Linux)
            { KeyboardCommand.MOD_META, UInputEventCode.KEY_LEFTMETA },
            { KeyboardCommand.MOD_SHIFT, UInputEventCode.KEY_LEFTSHIFT },
        };
        for (int lIdx = 0; lIdx < lKeys.length; lIdx++) {
            int[] lKey = lKeys[pDown ? lIdx : lKeys.length - 1 - lIdx];
            if ((pModifiers & lKey[0]) != 0) {
                if (pDown) {
                    keyDown(lKey[1]);
                } else {
                    keyUp(lKey[1]);
                }
                pauseAfterModifier();
            }
        }
    }

    private static void pauseAfterModifier() {
        try {
            Thread.sleep(16);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Linux: how long the modifiers stay down after a click. libinput's button debouncing (see
     * DOUBLE_CLICK_GAP_MS) holds back the release of a very short press, up to 25 ms: a
     * modifier released at once came up before the button, and the applications that look at
     * it when the button comes up saw a plain click.
     */
    private static final int MODIFIER_AFTER_CLICK_MS = 50;

    private static void pauseBeforeModifierRelease() {
        try {
            Thread.sleep(MODIFIER_AFTER_CLICK_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void mouseButtonAlone(MouseButtonCommand pCommand) {
        if (mWinMouse != null) {
            winMouseButton(pCommand);
            return;
        }
        if (mMacMouse != null) {
            macMouseButton(pCommand);
            return;
        }

        int lButton;
        switch (pCommand.getButton()) {
            case MouseButtonCommand.BUTTON_LEFT:
                lButton = UInputEventCode.BTN_LEFT;
                break;
            case MouseButtonCommand.BUTTON_RIGHT:
                lButton = UInputEventCode.BTN_RIGHT;
                break;
            case MouseButtonCommand.BUTTON_MIDDLE:
                lButton = UInputEventCode.BTN_MIDDLE;
                break;
            default:
                return;
        }

        switch (pCommand.getState()) {
            case MouseButtonCommand.STATE_DOWN:
                mUInputRobot.mouseDown(lButton);
                break;
            case MouseButtonCommand.STATE_UP:
                mUInputRobot.mouseUp(lButton);
                break;
            case MouseButtonCommand.STATE_CLICK:
                mUInputRobot.mouseDown(lButton);
                mUInputRobot.mouseUp(lButton);
                break;
            case MouseButtonCommand.STATE_DBLCLICK:
                mUInputRobot.mouseDown(lButton);
                mUInputRobot.mouseUp(lButton);
                pauseBetweenClicks();
                mUInputRobot.mouseDown(lButton);
                mUInputRobot.mouseUp(lButton);
                break;
            default:
                //noop
        }
    }

    /**
     * Gap between the two clicks of a double click. Sent back to back, they become ONE
     * click under Linux (seen with xev): libinput's button debouncing takes a release
     * followed by a press within a few ms for a worn switch bouncing, and filters it.
     * 50 ms is well above that, and well below any double-click time (500 ms on Windows).
     */
    private static final int DOUBLE_CLICK_GAP_MS = 50;

    private static void pauseBetweenClicks() {
        try {
            Thread.sleep(DOUBLE_CLICK_GAP_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void winMouseButton(MouseButtonCommand pCommand) {
        byte lButton = pCommand.getButton();

        switch (pCommand.getState()) {
            case MouseButtonCommand.STATE_DOWN:
                mWinMouse.buttonDown(lButton);
                break;
            case MouseButtonCommand.STATE_UP:
                mWinMouse.buttonUp(lButton);
                break;
            case MouseButtonCommand.STATE_CLICK:
                mWinMouse.buttonDown(lButton);
                mWinMouse.buttonUp(lButton);
                break;
            case MouseButtonCommand.STATE_DBLCLICK:
                mWinMouse.buttonDown(lButton);
                mWinMouse.buttonUp(lButton);
                pauseBetweenClicks();
                mWinMouse.buttonDown(lButton);
                mWinMouse.buttonUp(lButton);
                break;
            default:
                //noop
        }
    }

    /** As under Windows, with the click number: 2 on the second click of a double click. */
    private void macMouseButton(MouseButtonCommand pCommand) {
        byte lButton = pCommand.getButton();

        switch (pCommand.getState()) {
            case MouseButtonCommand.STATE_DOWN:
                mMacMouse.button(lButton, true, 1);
                break;
            case MouseButtonCommand.STATE_UP:
                mMacMouse.button(lButton, false, 1);
                break;
            case MouseButtonCommand.STATE_CLICK:
                mMacMouse.button(lButton, true, 1);
                mMacMouse.button(lButton, false, 1);
                break;
            case MouseButtonCommand.STATE_DBLCLICK:
                mMacMouse.button(lButton, true, 1);
                mMacMouse.button(lButton, false, 1);
                pauseBetweenClicks();
                mMacMouse.button(lButton, true, 2);
                mMacMouse.button(lButton, false, 2);
                break;
            default:
                //noop
        }
    }

    public synchronized void mouseWheel(MouseWheelCommand pCommand) {
        if (!hasBackend()) {
            return;
        }
        // Ctrl + wheel (zoom): the modifiers are held around the whole turn.
        pressModifiers(pCommand.getModifiers(), true);
        try {
            mouseWheelAlone(pCommand);
        } finally {
            pressModifiers(pCommand.getModifiers(), false);
        }
    }

    private void mouseWheelAlone(MouseWheelCommand pCommand) {
        // better compatibility if wheel commands are sent one by one
        int lCount = Math.abs(pCommand.getAmount());
        int lAmount = (pCommand.getAmount() < 0) ? -1 : 1;

        for (int lIdx = 0; lIdx < lCount; lIdx++) {
            if (mWinMouse != null) {
                mWinMouse.wheel(lAmount);
            } else if (mMacMouse != null) {
                mMacMouse.wheel(lAmount);
            } else {
                // positive is towards the user (java.awt.Robot's sign, the client's), but a
                // positive REL_WHEEL scrolls away from the user: the other way round
                mUInputRobot.mouseWheel(-lAmount);
            }
        }
    }

    private static boolean hasModifiers(KeyboardCommand pCommand) {
        return pCommand.isCtrl() || pCommand.isAlt() || pCommand.isMeta() || pCommand.isShift();
    }

    /**
     * Wraps the sequence with the modifiers of the command: pressed in order before it,
     * released in reverse order after it. With an empty sequence (no key), the
     * modifiers are pressed and released alone.
     *
     * The insertion index follows the number of modifiers already placed. A fixed
     * "add(1, ...)" for Alt assumed Ctrl was always there: with Alt alone, the
     * sequence became [key, Alt down, Alt up] and Alt+F4 closed nothing.
     */
    private static void addModifiers(KeyboardActionSequence pSeq, KeyboardCommand pCommand,
            int pCtrlCode, int pAltCode, int pMetaCode, int pShiftCode) {
        int lIdx = 0;

        if (pCommand.isCtrl()) {
            pSeq.add(lIdx++, new KeyboardAction(pCtrlCode, KeyboardAction.State.Down));
        }
        if (pCommand.isAlt()) {
            pSeq.add(lIdx++, new KeyboardAction(pAltCode, KeyboardAction.State.Down));
        }
        if (pCommand.isMeta()) {
            pSeq.add(lIdx++, new KeyboardAction(pMetaCode, KeyboardAction.State.Down));
        }
        if (pCommand.isShift()) {
            pSeq.add(lIdx++, new KeyboardAction(pShiftCode, KeyboardAction.State.Down));
        }
        if (pCommand.isShift()) {
            pSeq.add(new KeyboardAction(pShiftCode, KeyboardAction.State.Up));
        }
        if (pCommand.isMeta()) {
            pSeq.add(new KeyboardAction(pMetaCode, KeyboardAction.State.Up));
        }
        if (pCommand.isAlt()) {
            pSeq.add(new KeyboardAction(pAltCode, KeyboardAction.State.Up));
        }
        if (pCommand.isCtrl()) {
            pSeq.add(new KeyboardAction(pCtrlCode, KeyboardAction.State.Up));
        }
    }

    public void keyboard(KeyboardCommand pCommand) {
        if (pCommand.getCode() == KeyboardCommand.IME_SWITCH) {
            switchIme();
            return;
        }
        // the active layout read NOW, before typing -- and before taking the input
        // lock (see activeMap): the character leaves with the right map, even just after a
        // switch
        KeyboardMap lMap = (pCommand.getCode() > 0) ? activeMap() : null;
        typeCommand(pCommand, lMap, shortcutKeyOf(pCommand, lMap));
    }

    /**
     * A shortcut with a latin letter the active layout cannot type (Ctrl + c on a PC in
     * Arabic): the key the system reads as that letter, as a physical keyboard
     * does; -1 for anything else.
     */
    private int shortcutKeyOf(KeyboardCommand pCommand, KeyboardMap pMap) {
        int lCode = pCommand.getCode();
        boolean lShortcut = pCommand.isCtrl() || pCommand.isAlt() || pCommand.isMeta();
        boolean lLatin = ((lCode >= 'a') && (lCode <= 'z')) || ((lCode >= 'A') && (lCode <= 'Z'));
        if (!lShortcut || !lLatin || (pMap == null) || pMap.containsKey(lCode)) {
            return -1;
        }
        return mTables.shortcutKey(Character.toLowerCase((char) lCode));
    }

    /** How the IME was switched the last time (index in imeSwitchWays()), -1 until known. */
    private volatile int mImeSwitchWay = -1;

    /** How long a switch has to show in the detection before the next way is tried. */
    private static final int IME_SWITCH_WAIT_MS = 600;

    /** VK_HANGUL (VK_KANA): the 한/영 key of a Korean keyboard. */
    private static final int VK_HANGUL = 0x15;

    /** The ways to switch the IME's mode on this system, in the order they are tried. */
    private static String[] imeSwitchWays() {
        switch (Environnment.getOsFamily()) {
            case WINDOWS:
                return new String[] {"right Alt (scancode E0 38)", "VK_HANGUL"};
            case LINUX:
                return new String[] {"Hangul key", "Shift+Space"};
            default:
                return new String[0];
        }
    }

    /**
     * The phone's IME switch: the input method of the active layout goes from its
     * latin mode to its native one, or back. The key differs per system and the right one
     * was not certain: each way is tried until the detector sees the mode change, and the
     * one that worked is tried first from then on. The map changes with the mode: the
     * client is told in the answer to this very keystroke.
     */
    private void switchIme() {
        activeMap();
        LayoutDetector.Active lActive = mTables.currentActive();
        if ((lActive == null) || !lActive.imeModes) {
            System.out.println("IME switch: the active layout has no input method modes");
            return;
        }
        String[] lWays = imeSwitchWays();
        String lBefore = mTables.currentKey();
        int lFirst = Math.max(mImeSwitchWay, 0);
        for (int i = 0; i < lWays.length; i++) {
            int lWay = (lFirst + i) % lWays.length;
            pressImeSwitch(lWay);
            if (waitForMapChange(lBefore)) {
                if (mImeSwitchWay != lWay) {
                    System.out.println("IME switch: done by " + lWays[lWay]);
                    mImeSwitchWay = lWay;
                }
                return;
            }
        }
        System.out.println("IME switch: the mode did not change (tried: " + String.join(", ", lWays) + ")");
    }

    private synchronized void pressImeSwitch(int pWay) {
        if (!hasBackend()) {
            return;
        }
        if (mWinKeyboard != null) {
            if (pWay == 0) {
                pressKey(UInputEventCode.KEY_RIGHTALT);
            } else {
                mWinKeyboard.keyPressVirtual(VK_HANGUL);
            }
        } else if (mUInputRobot != null) {
            if (pWay == 0) {
                pressKey(UInputEventCode.KEY_HANGEUL);
            } else {
                physicalDown(UInputEventCode.KEY_LEFTSHIFT);
                pressKey(UInputEventCode.KEY_SPACE);
                physicalUp(UInputEventCode.KEY_LEFTSHIFT);
            }
        }
    }

    private void pressKey(int pCode) {
        try {
            physicalDown(pCode);
            Thread.sleep(16);
            physicalUp(pCode);
            Thread.sleep(16);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** True as soon as the map in use is no longer pBefore, false after IME_SWITCH_WAIT_MS. */
    private boolean waitForMapChange(String pBefore) {
        long lEnd = System.currentTimeMillis() + IME_SWITCH_WAIT_MS;
        do {
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
            activeMap();
            if (!java.util.Objects.equals(pBefore, mTables.currentKey())) {
                return true;
            }
        } while (System.currentTimeMillis() < lEnd);
        return false;
    }

    private synchronized void typeCommand(KeyboardCommand pCommand, KeyboardMap pMap, int pShortcutKey) {
        int lKeyCode;
        KeyboardAction.State lKeybState;
        KeyboardActionSequence lKeybActionSeq;

        if (!hasBackend()) {
            return;
        }

        lKeyCode = pCommand.getCode();
        if (lKeyCode == KeyboardCommand.NO_KEY) {
            // Modifiers alone (Alt for the menu bar, Super for the overview...)
            if (!hasModifiers(pCommand)) {
                return;
            }
            lKeybActionSeq = new KeyboardActionSequence();
        } else if (lKeyCode < 0) {
            lKeyCode = sentinelKey(lKeyCode);
            if (lKeyCode < 0) {
                return;
            }
            lKeybActionSeq = new KeyboardActionSequence();
            lKeybActionSeq.add(new KeyboardAction(lKeyCode, KeyboardAction.State.Press));
        } else {
            lKeybActionSeq = null;
            if (pMap != null) {
                lKeybActionSeq = pMap.get(lKeyCode);
            }
            if ((lKeybActionSeq == null) && (pShortcutKey > 0)) {
                // the capital of a shortcut letter: Shift, as Ctrl + Shift + C on a keyboard
                lKeybActionSeq = new KeyboardActionSequence();
                boolean lShift = Character.isUpperCase(lKeyCode);
                if (lShift) {
                    lKeybActionSeq.add(new KeyboardAction(UInputEventCode.KEY_LEFTSHIFT, KeyboardAction.State.Down));
                }
                lKeybActionSeq.add(new KeyboardAction(pShortcutKey, KeyboardAction.State.Press));
                if (lShift) {
                    lKeybActionSeq.add(new KeyboardAction(UInputEventCode.KEY_LEFTSHIFT, KeyboardAction.State.Up));
                }
            } else if (lKeybActionSeq == null) {
                if (!UNICODE_FALLBACK_ENABLED) {
                    logNotTyped(pMap);
                    return;
                }
                if (physicalUnicode(lKeyCode)) {
                    System.out.println("a character typed by the unicode method");
                } else {
                    logNotTyped(pMap);
                }
                return;
            }
            //clone in order to not modify mKeybMap
            lKeybActionSeq = lKeybActionSeq.clone();
        }

        // KEY_LEFTMETA: Super under uinput, the Windows key (E0 5B) with SendInput, Command
        // under macOS
        addModifiers(lKeybActionSeq, pCommand, UInputEventCode.KEY_LEFTCTRL,
                UInputEventCode.KEY_LEFTALT, UInputEventCode.KEY_LEFTMETA,
                UInputEventCode.KEY_LEFTSHIFT);

        try {
            lKeybActionSeq.check();
        } catch (Exception e) {
            e.printStackTrace();
            return;
        }

        for (KeyboardAction lKeybActionFe : lKeybActionSeq) {
            lKeyCode = lKeybActionFe.getCode();
            lKeybState = lKeybActionFe.getSate();

            if ((lKeybState == KeyboardAction.State.Down) || (lKeybState == KeyboardAction.State.Press)) {
                try {
                    physicalDown(lKeyCode);
                    Thread.sleep(16);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }

            if ((lKeybState == KeyboardAction.State.Up) || (lKeybState == KeyboardAction.State.Press)) {
                try {
                    physicalUp(lKeyCode);
                    Thread.sleep(16);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }
    }

    /**
     * The evdev key of a sentinel, or -1 if unknown. Function keys: explicit, NEVER
     * arithmetic -- KEY_F1..KEY_F10 are 59..68, but KEY_F11 = 87 and KEY_F12 = 88: a
     * computation like KEY_F1 + n would silently give two wrong keys.
     */
    private static int sentinelKey(int pSentinel) {
        switch (pSentinel) {
            case KeyboardCommand.BACKSPACE:
                return UInputEventCode.KEY_BACKSPACE;
            case KeyboardCommand.TAB:
                return UInputEventCode.KEY_TAB;
            case KeyboardCommand.ENTER:
                return UInputEventCode.KEY_ENTER;
            case KeyboardCommand.LEFT:
                return UInputEventCode.KEY_LEFT;
            case KeyboardCommand.UP:
                return UInputEventCode.KEY_UP;
            case KeyboardCommand.RIGHT:
                return UInputEventCode.KEY_RIGHT;
            case KeyboardCommand.DOWN:
                return UInputEventCode.KEY_DOWN;
            case KeyboardCommand.ESC:
                return UInputEventCode.KEY_ESC;
            case KeyboardCommand.INSERT:
                return UInputEventCode.KEY_INSERT;
            case KeyboardCommand.DELETE:
                return UInputEventCode.KEY_DELETE;
            case KeyboardCommand.HOME:
                return UInputEventCode.KEY_HOME;
            case KeyboardCommand.END:
                return UInputEventCode.KEY_END;
            case KeyboardCommand.PAGE_UP:
                return UInputEventCode.KEY_PAGEUP;
            case KeyboardCommand.PAGE_DOWN:
                return UInputEventCode.KEY_PAGEDOWN;
            case KeyboardCommand.F1:
                return UInputEventCode.KEY_F1;
            case KeyboardCommand.F2:
                return UInputEventCode.KEY_F2;
            case KeyboardCommand.F3:
                return UInputEventCode.KEY_F3;
            case KeyboardCommand.F4:
                return UInputEventCode.KEY_F4;
            case KeyboardCommand.F5:
                return UInputEventCode.KEY_F5;
            case KeyboardCommand.F6:
                return UInputEventCode.KEY_F6;
            case KeyboardCommand.F7:
                return UInputEventCode.KEY_F7;
            case KeyboardCommand.F8:
                return UInputEventCode.KEY_F8;
            case KeyboardCommand.F9:
                return UInputEventCode.KEY_F9;
            case KeyboardCommand.F10:
                return UInputEventCode.KEY_F10;
            case KeyboardCommand.F11:
                return UInputEventCode.KEY_F11;
            case KeyboardCommand.F12:
                return UInputEventCode.KEY_F12;
            default:
                return -1;
        }
    }

    public synchronized void keyDown(int pKeyCode) {
        if (hasBackend()) {
            physicalDown(pKeyCode);
        }
    }

    public synchronized void keyUp(int pKeyCode) {
        if (hasBackend()) {
            physicalUp(pKeyCode);
        }
    }

}
