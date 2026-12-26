package boolgasoft.driss.device;

import boolgasoft.driss.App;
import boolgasoft.driss.tools.Environnment;

import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import com.sun.jna.platform.mac.CoreFoundation;
import com.sun.jna.platform.unix.X11;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.Tlhelp32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.NativeLongByReference;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The active keyboard layout, as the system tells it. Read at each keystroke, BEFORE typing it; never while
 * no client is connected. Unknown when the system cannot tell -- the caller then keeps the
 * last table, it never guesses.
 *
 * One log line per change: the layout, the Korean mode, or why it is unknown.
 */
public final class LayoutDetector {

    /** What the detector tells. */
    public static final class Active {

        /** The layout as the system names it (the keyboard map header's), or null if unknown. */
        final String id;

        /** Korean input method in hangul mode: the jamo table. */
        final boolean hangul;

        /** Why the layout is unknown, or null. */
        final String unknownReason;

        /** Linux: rules, model, layout, variant, options -- to compute the table. */
        final String[] xkbNames;

        /**
         * The layout is an input method with two modes, latin and native, switched by one key
         * (the Korean IME under Windows, ibus-hangul): the phone offers that switch.
         * Not under macOS, where the modes are input sources of their own.
         */
        final boolean imeModes;

        /**
         * An input method with modes whose mode is not known yet (IBus tells it at the first
         * switch): its latin table meanwhile, and the switch offered to the phone.
         */
        final boolean modeUnknown;

        /** GNOME: what told the layout, for the log only; or null. */
        private String mOrigin;

        private Active(String pId, boolean pHangul, String pUnknownReason, String[] pXkbNames, boolean pImeModes,
                boolean pModeUnknown) {
            id = pId;
            hangul = pHangul;
            unknownReason = pUnknownReason;
            xkbNames = pXkbNames;
            imeModes = pImeModes;
            modeUnknown = pModeUnknown;
        }

        static Active known(String pId, boolean pHangul, String[] pXkbNames) {
            return new Active(pId, pHangul, null, pXkbNames, false, false);
        }

        static Active withImeModes(String pId, boolean pHangul, String[] pXkbNames) {
            return new Active(pId, pHangul, null, pXkbNames, true, false);
        }

        static Active withUnknownImeMode(String pId, String[] pXkbNames) {
            return new Active(pId, false, null, pXkbNames, true, true);
        }

        static Active unknown(String pReason) {
            return new Active(null, false, pReason, null, false, false);
        }

        Active from(String pOrigin) {
            mOrigin = pOrigin;
            return this;
        }

        /**
         * The table's key: a layout, and its IME modes apart -- under ibus-hangul the layout
         * may be the latin one (fr+oss): the Korean IME in latin mode is then another
         * key than the French source, or the switch between them would go unseen.
         */
        String key() {
            return id + (hangul ? "#hangul" : modeUnknown ? "#imeModeUnknown" : imeModes ? "#latin" : "");
        }

        String describe() {
            return (id == null) ? "unknown (" + unknownReason + ")"
                    : id + (hangul ? ", hangul mode" : modeUnknown ? ", Korean IME, mode not known yet (latin table)"
                            : imeModes ? ", Korean IME in latin mode" : "")
                            + ((mOrigin == null) ? "" : " (" + mOrigin + ")");
        }
    }

    private interface Reader {

        Active read();

        /** The first client connected: start what watches (Linux). */
        default void startWatching() {
        }

        /** The last client gone: stop it. */
        default void stopWatching() {
        }
    }

    private static volatile boolean sLogAgain;

    private final Reader mReader;
    private String mLastDescription;
    private int mClients;

    private LayoutDetector(Reader pReader) {
        mReader = pReader;
    }

    static LayoutDetector create() {
        switch (Environnment.getOsFamily()) {
            case WINDOWS:
                return new LayoutDetector(new WindowsReader());
            case MACINTOSH:
                return new LayoutDetector(new MacReader());
            case LINUX:
                return new LayoutDetector(new LinuxReader());
            default:
                return new LayoutDetector(() -> Active.unknown("no detection on this system"));
        }
    }

    /** The next detection writes its line again, as after a change: after the log is cleared. */
    public static void logAgain() {
        sLogAgain = true;
    }

    /** The active layout now; one log line when it changed. */
    synchronized Active current() {
        Active lActive;
        try {
            lActive = mReader.read();
        } catch (Throwable e) {
            lActive = Active.unknown("error:" + e.getClass().getSimpleName());
        }
        String lDescription = lActive.describe();
        if (sLogAgain || !lDescription.equals(mLastDescription)) {
            sLogAgain = false;
            mLastDescription = lDescription;
            System.out.println("layout: " + lDescription);
        }
        return lActive;
    }

    synchronized void clientConnected() {
        if (mClients++ == 0) {
            mReader.startWatching();
        }
    }

    synchronized void clientDisconnected() {
        if ((mClients > 0) && (--mClients == 0)) {
            mReader.stopWatching();
        }
    }

    /** Runs a command and returns its first output line, or null. */
    private static String command(String... pArgs) {
        List<String> lLines = commandLines(pArgs);
        return lLines.isEmpty() ? null : lLines.get(0);
    }

    /** Runs a command and returns its output lines; none if it cannot run. */
    private static List<String> commandLines(String... pArgs) {
        try {
            Process lProcess = new ProcessBuilder(pArgs).redirectErrorStream(true).start();
            List<String> lLines = new ArrayList<>();
            try (BufferedReader lIn = new BufferedReader(
                    new InputStreamReader(lProcess.getInputStream(), StandardCharsets.UTF_8))) {
                for (String lLine; (lLine = lIn.readLine()) != null; ) {
                    lLines.add(lLine);
                }
            }
            lProcess.waitFor();
            return lLines;
        } catch (Exception e) {
            return List.of();
        }
    }

    // ------------------------------------------------------------------------------------
    // Windows

    private interface Imm32 extends StdCallLibrary {

        Imm32 INSTANCE = Native.load("imm32", Imm32.class, W32APIOptions.DEFAULT_OPTIONS);

        WinDef.HWND ImmGetDefaultIMEWnd(WinDef.HWND pWnd);
    }

    /**
     * The layout of the thread owning the foreground window: for a UWP app, its
     * child window's (the frame belongs to ApplicationFrameHost); for a console, the conhost.exe
     * thread owning the window. Korean: the IME's mode by WM_IME_CONTROL.
     */
    private static final class WindowsReader implements Reader {

        private static final int WM_IME_CONTROL = 0x0283;
        private static final int IMC_GETCONVERSIONMODE = 0x0001;
        private static final int IMC_GETOPENSTATUS = 0x0005;
        private static final int SMTO_ABORTIFHUNG = 0x0002;
        private static final int PROCESS_QUERY_LIMITED_INFORMATION = 0x1000;
        private static final int LANG_KOREAN = 0x0412;

        /**
         * Windows whose keys go to ANOTHER machine (remote desktop, VNC, virtual machines): the
         * local layout would be a wrong answer -- unknown.
         */
        private static final Set<String> REMOTE = new HashSet<>(Arrays.asList(
                "mstsc.exe", "msrdc.exe", "rdcman.exe", "mremoteng.exe",
                "vncviewer.exe", "tvnviewer.exe", "anydesk.exe", "teamviewer.exe",
                "vmware.exe", "vmplayer.exe", "vmware-vmx.exe", "virtualboxvm.exe", "vmconnect.exe"));

        @Override
        public Active read() {
            WinDef.HWND lForeground = User32.INSTANCE.GetForegroundWindow();
            if (lForeground == null) {
                return Active.unknown("no foreground window");
            }
            IntByReference lPid = new IntByReference();
            int lThread = User32.INSTANCE.GetWindowThreadProcessId(lForeground, lPid);
            String lApp = processName(lPid.getValue());
            if (REMOTE.contains(lApp.toLowerCase(Locale.ROOT))) {
                return Active.unknown("keys go to another machine: " + lApp);
            }
            String lClass = className(lForeground);
            WinDef.HWND lImeWindow = lForeground;
            if ("ApplicationFrameWindow".equals(lClass)) {
                WinDef.HWND lCore = childOfOtherProcess(lForeground, lPid.getValue());
                if (lCore == null) {
                    return Active.unknown("UWP app not ready");
                }
                lThread = User32.INSTANCE.GetWindowThreadProcessId(lCore, new IntByReference());
                lImeWindow = lCore;
            } else if ("ConsoleWindowClass".equals(lClass)) {
                lThread = conhostThread(lPid.getValue(), lForeground);
                if (lThread == 0) {
                    return Active.unknown("console layout not readable");
                }
            }
            WinDef.HKL lHkl = User32.INSTANCE.GetKeyboardLayout(lThread);
            if (lHkl == null) {
                return Active.unknown("layout not readable (" + lApp + ")");
            }
            long lValue = Pointer.nativeValue(lHkl.getPointer()) & 0xffffffffL;
            String lId = String.format("%08x", lValue);
            if ((lValue & 0xffff) != LANG_KOREAN) {
                return Active.known(lId, false, null);
            }
            WinDef.HWND lIme = Imm32.INSTANCE.ImmGetDefaultIMEWnd(lImeWindow);
            long lOpen = (lIme == null) ? -1 : imeControl(lIme, IMC_GETOPENSTATUS);
            long lMode = (lIme == null) ? -1 : imeControl(lIme, IMC_GETCONVERSIONMODE);
            if ((lOpen < 0) || (lMode < 0)) {
                return Active.unknown("Korean IME mode not readable (" + lApp + ")");
            }
            // seen: open 1 and mode bit 0 (native) in hangul, open 0 in latin
            return Active.withImeModes(lId, (lOpen == 1) && ((lMode & 1) != 0), null);
        }

        /** The thread of conhost.exe owning the console window, or 0. */
        private static int conhostThread(int pConsolePid, WinDef.HWND pWindow) {
            int lConhost = -1;
            int lParent = -1;
            java.util.Map<Integer, String> lNames = new java.util.HashMap<>();
            WinNT.HANDLE lProcesses = Kernel32.INSTANCE.CreateToolhelp32Snapshot(
                    Tlhelp32.TH32CS_SNAPPROCESS, new WinDef.DWORD(0));
            try {
                Tlhelp32.PROCESSENTRY32 lEntry = new Tlhelp32.PROCESSENTRY32();
                boolean lMore = Kernel32.INSTANCE.Process32First(lProcesses, lEntry);
                while (lMore) {
                    int lPid = lEntry.th32ProcessID.intValue();
                    String lName = Native.toString(lEntry.szExeFile);
                    lNames.put(lPid, lName);
                    if ((lEntry.th32ParentProcessID.intValue() == pConsolePid) && "conhost.exe".equalsIgnoreCase(lName)) {
                        lConhost = lPid;
                    }
                    if (lPid == pConsolePid) {
                        lParent = lEntry.th32ParentProcessID.intValue();
                    }
                    lMore = Kernel32.INSTANCE.Process32Next(lProcesses, lEntry);
                }
            } finally {
                Kernel32.INSTANCE.CloseHandle(lProcesses);
            }
            // usually its child; its parent when started as "conhost.exe cmd.exe"
            if ((lConhost < 0) && "conhost.exe".equalsIgnoreCase(lNames.get(lParent))) {
                lConhost = lParent;
            }
            if (lConhost < 0) {
                return 0;
            }
            WinNT.HANDLE lSnapshot = Kernel32.INSTANCE.CreateToolhelp32Snapshot(
                    Tlhelp32.TH32CS_SNAPTHREAD, new WinDef.DWORD(0));
            try {
                Tlhelp32.THREADENTRY32 lThread = new Tlhelp32.THREADENTRY32();
                boolean lMore = Kernel32.INSTANCE.Thread32First(lSnapshot, lThread);
                while (lMore) {
                    if ((lThread.th32OwnerProcessID == lConhost) && ownsWindow(lThread.th32ThreadID, pWindow)) {
                        return lThread.th32ThreadID;
                    }
                    lMore = Kernel32.INSTANCE.Thread32Next(lSnapshot, lThread);
                }
            } finally {
                Kernel32.INSTANCE.CloseHandle(lSnapshot);
            }
            return 0;
        }

        private static boolean ownsWindow(int pThread, WinDef.HWND pWindow) {
            boolean[] lFound = new boolean[1];
            User32.INSTANCE.EnumThreadWindows(pThread, (pWnd, pData) -> {
                lFound[0] = pWnd.equals(pWindow);
                return !lFound[0];
            }, null);
            return lFound[0];
        }

        private static String className(WinDef.HWND pWnd) {
            char[] lBuf = new char[256];
            int lLen = User32.INSTANCE.GetClassName(pWnd, lBuf, lBuf.length);
            return new String(lBuf, 0, Math.max(0, lLen));
        }

        private static String processName(int pPid) {
            WinNT.HANDLE lProcess = Kernel32.INSTANCE.OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pPid);
            if (lProcess == null) {
                return "pid" + pPid;
            }
            try {
                char[] lBuf = new char[1024];
                IntByReference lLen = new IntByReference(lBuf.length);
                if (!Kernel32.INSTANCE.QueryFullProcessImageName(lProcess, 0, lBuf, lLen)) {
                    return "pid" + pPid;
                }
                String lPath = new String(lBuf, 0, lLen.getValue());
                return lPath.substring(lPath.lastIndexOf('\\') + 1);
            } finally {
                Kernel32.INSTANCE.CloseHandle(lProcess);
            }
        }

        private static WinDef.HWND childOfOtherProcess(WinDef.HWND pParent, int pPid) {
            WinDef.HWND[] lFound = new WinDef.HWND[1];
            User32.INSTANCE.EnumChildWindows(pParent, (pChild, pData) -> {
                IntByReference lPid = new IntByReference();
                User32.INSTANCE.GetWindowThreadProcessId(pChild, lPid);
                if (lPid.getValue() != pPid) {
                    lFound[0] = pChild;
                    return false;
                }
                return true;
            }, null);
            return lFound[0];
        }

        /** The IME's answer, or -1 if the message did not go through (elevated window...). */
        private static long imeControl(WinDef.HWND pIme, int pCommand) {
            WinDef.DWORDByReference lResult = new WinDef.DWORDByReference();
            WinDef.LRESULT lSent = User32.INSTANCE.SendMessageTimeout(pIme, WM_IME_CONTROL,
                    new WinDef.WPARAM(pCommand), new WinDef.LPARAM(0), SMTO_ABORTIFHUNG, 100, lResult);
            return (lSent.longValue() == 0) ? -1 : lResult.getValue().longValue();
        }
    }

    // ------------------------------------------------------------------------------------
    // macOS

    private interface TextInputSources extends Library {

        TextInputSources INSTANCE = Native.load("Carbon", TextInputSources.class);

        Pointer TISCopyCurrentKeyboardInputSource();

        Pointer TISCopyCurrentKeyboardLayoutInputSource();

        Pointer TISGetInputSourceProperty(Pointer pSource, Pointer pKey);
    }

    /**
     * The current input source and the keyboard layout under it, read on the main thread
     * (MacMainThread). Korean: the hangul mode IS the source (com.apple.inputmethod.Korean...);
     * back to latin is another source.
     */
    private static final class MacReader implements Reader {

        private static final long MAIN_TIMEOUT_MS = 1000;

        @Override
        public Active read() {
            String lBoth = MacMainThread.call(MacReader::readHere, MAIN_TIMEOUT_MS);
            int lBar = (lBoth == null) ? -1 : lBoth.indexOf('|');
            if (lBar < 0) {
                return Active.unknown("macOS: " + lBoth);
            }
            String lSource = lBoth.substring(0, lBar);
            String lLayout = lBoth.substring(lBar + 1);
            return Active.known(lLayout, lSource.startsWith("com.apple.inputmethod.Korean"), null);
        }

        /** On the main thread only: "sourceId|layoutId", or why not. */
        private static String readHere() {
            String lSource = id(TextInputSources.INSTANCE.TISCopyCurrentKeyboardInputSource());
            String lLayout = id(TextInputSources.INSTANCE.TISCopyCurrentKeyboardLayoutInputSource());
            if ((lSource == null) || (lLayout == null)) {
                return "no input source";
            }
            return lSource + "|" + lLayout;
        }

        /** The source's id, then releases it (it comes from a Copy function). */
        private static String id(Pointer pSource) {
            if (pSource == null) {
                return null;
            }
            try {
                Pointer lKey = NativeLibrary.getInstance("Carbon")
                        .getGlobalVariableAddress("kTISPropertyInputSourceID").getPointer(0);
                Pointer lValue = TextInputSources.INSTANCE.TISGetInputSourceProperty(pSource, lKey);
                return (lValue == null) ? null : new CoreFoundation.CFStringRef(lValue).stringValue();
            } finally {
                CoreFoundation.INSTANCE.CFRelease(new CoreFoundation.CFTypeRef(pSource));
            }
        }
    }

    // ------------------------------------------------------------------------------------
    // Linux

    private interface Xlib extends Library {

        Xlib INSTANCE = Native.load("X11", Xlib.class);

        int XkbGetState(X11.Display pDisplay, int pDeviceSpec, Pointer pState);

        /** An int, not a boolean: JNA's true (-1) becomes the byte 0xff, BadValue. */
        X11.Atom XInternAtom(X11.Display pDisplay, String pName, int pOnlyIfExists);
    }

    private interface Xi extends Library {

        Xi INSTANCE = Native.load("Xi", Xi.class);

        /** XDeviceInfo.use of a keyboard attached to the core one (XI.h). */
        int IS_X_EXTENSION_KEYBOARD = 3;

        Pointer XListInputDevices(X11.Display pDisplay, IntByReference pCount);

        void XFreeDeviceList(Pointer pList);
    }

    /**
     * Under GNOME (X11 and Wayland): its input sources, the active one chosen by GnomeSources
     * -- watched by "gsettings monitor" while a client is connected. Elsewhere under
     * X11: _XKB_RULES_NAMES and the active XKB group. Wayland outside GNOME: unknown.
     *
     * Korean (IBus, ibus-hangul): the mode from the "InputMode" property on IBus's bus,
     * watched by dbus-monitor while a client is connected:
     * announced when the engine starts and at each switch; unknown until then. IBus does not
     * depend on the desktop: outside GNOME, under X11, the active engine comes from
     * IBus too -- "ibus engine" when the watch starts, then its GlobalEngineChanged signal.
     */
    private static final class LinuxReader implements Reader {

        private static final String GNOME_SCHEMA = "org.gnome.desktop.input-sources";

        private final boolean mGnome;
        private final boolean mWayland;
        private X11.Display mDisplay;

        /** GNOME's settings while watched, as gsettings prints them; null: not watched. */
        private volatile String mSources;
        private volatile String mMru;
        /** GNOME without any source: the system's layout, read once per watch. */
        private GnomeSources.Source mSystemSource;
        private volatile String mImeMode = "unknown";
        /** Outside GNOME: IBus's active engine (hangul, xkb:fr:oss:fra...), or null. */
        private volatile String mEngine;
        private RelayedProcess mSourcesWatch;
        private RelayedProcess mImeWatch;

        LinuxReader() {
            String lDesktop = System.getenv("XDG_CURRENT_DESKTOP");
            mGnome = (lDesktop != null) && lDesktop.toUpperCase(Locale.ROOT).contains("GNOME");
            mWayland = "wayland".equals(System.getenv("XDG_SESSION_TYPE"));
        }

        @Override
        public synchronized void startWatching() {
            if (mGnome) {
                mSystemSource = null;
                mSources = gnomeSetting("sources");
                mMru = gnomeSetting("mru-sources");
                // the whole schema: both settings, one process
                mSourcesWatch = RelayedProcess.start("gnome-sources-monitor",
                        "gsettings monitor " + GNOME_SCHEMA, this::gnomeSettingChanged);
            }
            if (command("ibus", "version") != null) {
                String lAddress = command("ibus", "address");
                if ((lAddress != null) && !lAddress.isEmpty() && !lAddress.contains("'")) {
                    if (!mGnome) {
                        mEngine = command("ibus", "engine");
                        if (!mWayland && "hangul".equals(mEngine)) {
                            applyKoreanKeymap();
                        }
                    }
                    mImeWatch = RelayedProcess.start("ibus-mode-monitor", "dbus-monitor --address '" + lAddress
                            + "' \"member='UpdateProperty'\" \"member='RegisterProperties'\""
                            + " \"member='GlobalEngineChanged'\"", new InputModeParser());
                }
            }
        }

        @Override
        public synchronized void stopWatching() {
            if (mSourcesWatch != null) {
                mSourcesWatch.stop();
                mSourcesWatch = null;
            }
            // no longer watched: read again when asked
            mSources = null;
            mMru = null;
            if (mImeWatch != null) {
                mImeWatch.stop();
                mImeWatch = null;
            }
            mImeMode = "unknown";
            mEngine = null;
        }

        private static String gnomeSetting(String pKey) {
            return command("gsettings", "get", GNOME_SCHEMA, pKey);
        }

        /** A line of "gsettings monitor": "mru-sources: [('xkb', 'fr+oss')]". */
        private void gnomeSettingChanged(String pLine) {
            int lColon = pLine.indexOf(':');
            if (lColon < 0) {
                return;
            }
            String lKey = pLine.substring(0, lColon).trim();
            String lValue = pLine.substring(lColon + 1).trim();
            GnomeSources.Source lBefore = GnomeSources.active(mSources, mMru);
            if ("sources".equals(lKey)) {
                mSources = lValue;
            } else if ("mru-sources".equals(lKey)) {
                mMru = lValue;
            } else {
                return;
            }
            GnomeSources.Source lAfter = GnomeSources.active(mSources, mMru);
            if ((lBefore == null) || (lAfter == null) || !lBefore.getType().equals(lAfter.getType())
                    || !lBefore.getName().equals(lAfter.getName())) {
                mImeMode = "unknown";   // another engine: its mode comes next
            }
        }

        /** The source GNOME types with, or null if nothing tells it. */
        private GnomeSources.Source gnomeSource() {
            // not watched (no client: the keyboard check): read now
            boolean lWatched = (mSourcesWatch != null);
            String lSources = lWatched ? mSources : gnomeSetting("sources");
            String lMru = lWatched ? mMru : gnomeSetting("mru-sources");
            GnomeSources.Source lSource = GnomeSources.active(lSources, lMru);
            if ((lSource != null) || !GnomeSources.isList(lSources)) {
                return lSource;
            }
            if (!lWatched || (mSystemSource == null)) {
                mSystemSource = GnomeSources.system(commandLines("localectl", "status"), defaultKeyboard());
            }
            return mSystemSource;
        }

        private static List<String> defaultKeyboard() {
            try {
                return Files.readAllLines(Path.of("/etc/default/keyboard"));
            } catch (Exception e) {
                return List.of();   // not a Debian
            }
        }

        /**
         * After a line string "InputMode", the property's FIRST uint32 is its type, the
         * SECOND its state: 1 hangul (symbol 한), 0 latin (EN) -- seen with dbus-monitor.
         * After the GlobalEngineChanged signal, its string is the new engine.
         */
        private final class InputModeParser implements java.util.function.Consumer<String> {

            private boolean mInMode;
            private int mUint32Seen;
            private boolean mInEngine;

            @Override
            public void accept(String pLine) {
                String lTrim = pLine.trim();
                if (!mGnome && lTrim.startsWith("signal ") && lTrim.contains("member=GlobalEngineChanged")) {
                    mInEngine = true;
                    mInMode = false;
                } else if (mInEngine && lTrim.startsWith("string \"")) {
                    String lEngine = lTrim.substring("string \"".length(), lTrim.length() - 1);
                    if (!lEngine.equals(mEngine)) {
                        mImeMode = "unknown";   // another engine: its mode comes next
                    }
                    mEngine = lEngine;
                    mInEngine = false;
                } else if (lTrim.equals("string \"InputMode\"")) {
                    mInMode = true;
                    mUint32Seen = 0;
                } else if (mInMode && lTrim.startsWith("uint32 ")) {
                    if (++mUint32Seen == 2) {
                        mImeMode = lTrim.equals("uint32 1") ? "hangul" : lTrim.equals("uint32 0") ? "latin" : "unknown";
                        mInMode = false;
                    }
                } else if (lTrim.startsWith("signal ") || lTrim.startsWith("method call ")) {
                    mInMode = false;
                    mInEngine = false;
                }
            }
        }

        @Override
        public synchronized Active read() {
            String[] lX11 = x11Names();
            if (mGnome) {
                GnomeSources.Source lSource = gnomeSource();
                if (lSource == null) {
                    return Active.unknown("neither GNOME's input sources nor the system's layout readable");
                }
                String lType = lSource.getType();
                String lName = lSource.getName();
                String lRules = (lX11 != null) ? lX11[0] : "evdev";
                String lModel = (lX11 != null) ? lX11[1] : "pc105";
                if ("xkb".equals(lType)) {
                    int lPlus = lName.indexOf('+');
                    String lLayout = (lPlus < 0) ? lName : lName.substring(0, lPlus);
                    String lVariant = (lPlus < 0) ? "" : lName.substring(lPlus + 1);
                    return Active.known(lName, false, new String[] {lRules, lModel, lLayout, lVariant, ""})
                            .from(lSource.getOrigin());
                }
                if ("ibus".equals(lType) && "hangul".equals(lName)) {
                    // the XKB layout GNOME sets under ibus-hangul: kr (seen, also as the
                    // active group). Over a French source, the digits row still
                    // gives & é " -- the physical keyboard too: a known limit, not read.
                    return korean(lRules, lModel).from(lSource.getOrigin());
                }
                return Active.unknown("input method " + lType + ":" + lName);
            }
            if (mWayland) {
                return Active.unknown("Wayland outside GNOME");
            }
            if (lX11 == null) {
                return Active.unknown("X11 layout not readable");
            }
            if ("hangul".equals(mEngine)) {
                return korean(lX11[0], lX11[1]);
            }
            String lId = lX11[2] + (lX11[3].isEmpty() ? "" : "+" + lX11[3]);
            return Active.known(lId, false, lX11);
        }

        /**
         * ibus-hangul: always kr, never the names X11 publishes -- under LXDE they said
         * fr+latin9 when the Korean engine was already active, while the keys gave kr's
         * digits; under GNOME, kr. With kr, DRISS types as the physical
         * keyboard does on both desktops.
         */
        private Active korean(String pRules, String pModel) {
            String lMode = mImeMode;
            String[] lNames = {pRules, pModel, "kr", "", ""};
            String lId = "kr";
            if ("unknown".equals(lMode)) {
                // IBus tells the mode only at a switch: after a connection, not before the
                // first one -- the latin table meanwhile, never an empty one
                return Active.withUnknownImeMode(lId, lNames);
            }
            return Active.withImeModes(lId, "hangul".equals(lMode), lNames);
        }

        /**
         * Outside GNOME, IBus's panel sets the engine's keymap (setxkbmap) at each engine
         * change, on the keyboards that exist then: DRISS's virtual keyboard, created later,
         * keeps the default keymap -- digits and punctuation from DRISS followed it, while the
         * physical keyboard gave kr's (LXDE). So kr(kr104), as IBus sets it, is
         * applied to the virtual keyboard alone: neither the physical keyboard nor
         * _XKB_RULES_NAMES change.
         */
        private static void applyKoreanKeymap() {
            long lId = virtualKeyboardId();
            if (lId < 0) {
                System.out.println("virtual keyboard keymap: not applied (virtual keyboard not found in X11)");
                return;
            }
            try {
                Process lProcess = new ProcessBuilder("sh", "-c",
                        "setxkbmap -layout kr -variant kr104 -print | xkbcomp -i " + lId + " - \"$DISPLAY\"")
                        .redirectErrorStream(true).start();
                String lLast = null;
                try (BufferedReader lIn = new BufferedReader(
                        new InputStreamReader(lProcess.getInputStream(), StandardCharsets.UTF_8))) {
                    for (String lLine; (lLine = lIn.readLine()) != null; ) {
                        lLast = lLine;
                    }
                }
                int lExit = lProcess.waitFor();
                System.out.println("virtual keyboard keymap: " + ((lExit == 0) ? "kr(kr104) applied"
                        : "not applied (exit code " + lExit + ": " + lLast + ")"));
            } catch (Exception e) {
                System.out.println("virtual keyboard keymap: not applied (" + e.getMessage() + ")");
            }
        }

        /**
         * The X11 id of DRISS's virtual keyboard (libXi's XListInputDevices: the xinput tool
         * is a separate package, missing under LXDE), or -1. XDeviceInfo: XID id, Atom type,
         * char *name, int num_classes, int use, XAnyClassPtr inputclassinfo.
         */
        private static long virtualKeyboardId() {
            String lName = App.getName() + " Virtual Device";
            X11.Display lDisplay = null;
            Pointer lList = null;
            try {
                lDisplay = X11.INSTANCE.XOpenDisplay(null);
                if (lDisplay == null) {
                    return -1;
                }
                IntByReference lCount = new IntByReference();
                lList = Xi.INSTANCE.XListInputDevices(lDisplay, lCount);
                if (lList == null) {
                    return -1;
                }
                int lLong = Native.LONG_SIZE;
                int lPointer = Native.POINTER_SIZE;
                int lSize = 2 * lLong + 2 * lPointer + 8;
                for (int i = 0; i < lCount.getValue(); i++) {
                    long lBase = (long) i * lSize;
                    Pointer lDeviceName = lList.getPointer(lBase + 2 * lLong);
                    int lUse = lList.getInt(lBase + 2 * lLong + lPointer + 4);
                    if ((lUse == Xi.IS_X_EXTENSION_KEYBOARD) && (lDeviceName != null)
                            && lName.equals(lDeviceName.getString(0, "UTF-8"))) {
                        return (lLong == 8) ? lList.getLong(lBase) : (lList.getInt(lBase) & 0xffffffffL);
                    }
                }
                return -1;
            } catch (Throwable e) {
                return -1;
            } finally {
                if (lList != null) {
                    Xi.INSTANCE.XFreeDeviceList(lList);
                }
                if (lDisplay != null) {
                    X11.INSTANCE.XCloseDisplay(lDisplay);
                }
            }
        }

        /** rules, model, layout, variant, options of the active XKB group, or null. */
        private String[] x11Names() {
            try {
                if (mDisplay == null) {
                    mDisplay = X11.INSTANCE.XOpenDisplay(null);
                    if (mDisplay == null) {
                        return null;
                    }
                }
                X11.Atom lAtom = Xlib.INSTANCE.XInternAtom(mDisplay, "_XKB_RULES_NAMES", 1);
                if ((lAtom == null) || (lAtom.longValue() == 0)) {
                    return null;
                }
                PointerByReference lProp = new PointerByReference();
                NativeLongByReference lItems = new NativeLongByReference();
                int lStatus = X11.INSTANCE.XGetWindowProperty(mDisplay, X11.INSTANCE.XDefaultRootWindow(mDisplay),
                        lAtom, new NativeLong(0), new NativeLong(1024), false, new X11.Atom(0),
                        new X11.AtomByReference(), new IntByReference(), lItems, new NativeLongByReference(), lProp);
                if ((lStatus != 0) || (lProp.getValue() == null)) {
                    return null;
                }
                String[] lFields;
                try {
                    byte[] lBytes = lProp.getValue().getByteArray(0, (int) lItems.getValue().longValue());
                    lFields = new String(lBytes, StandardCharsets.UTF_8).split("\0", -1);
                } finally {
                    X11.INSTANCE.XFree(lProp.getValue());
                }
                if (lFields.length < 3) {
                    return null;
                }
                Memory lState = new Memory(64);
                lState.clear();
                int lGroup = (Xlib.INSTANCE.XkbGetState(mDisplay, 0x0100, lState) == 0) ? (lState.getByte(0) & 0xff) : 0;
                String[] lLayouts = lFields[2].split(",", -1);
                String[] lVariants = (lFields.length > 3) ? lFields[3].split(",", -1) : new String[0];
                if (lGroup >= lLayouts.length) {
                    lGroup = 0;
                }
                return new String[] {lFields[0], (lFields.length > 1) ? lFields[1] : "pc105", lLayouts[lGroup],
                        (lGroup < lVariants.length) ? lVariants[lGroup] : "", (lFields.length > 4) ? lFields[4] : ""};
            } catch (Throwable e) {
                return null;
            }
        }
    }
}
