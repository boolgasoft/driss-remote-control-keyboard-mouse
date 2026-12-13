package boolgasoft.driss.device;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.platform.mac.CoreFoundation;

/**
 * The few Quartz event services (CoreGraphics) the macOS keyboard and mouse need, via JNA.
 * Posting events needs the Accessibility permission, as java.awt.Robot did.
 */
final class MacEvents {

    /** kCGEventSourceStateHIDSystemState: the events combine with the real keyboard's state. */
    static final int SOURCE_STATE_HID = 1;

    /** kCGHIDEventTap: posted where a real keyboard and mouse enter the system. */
    static final int TAP_HID = 0;

    // CGEventType
    static final int LEFT_MOUSE_DOWN = 1;
    static final int LEFT_MOUSE_UP = 2;
    static final int RIGHT_MOUSE_DOWN = 3;
    static final int RIGHT_MOUSE_UP = 4;
    static final int MOUSE_MOVED = 5;
    static final int LEFT_MOUSE_DRAGGED = 6;
    static final int RIGHT_MOUSE_DRAGGED = 7;
    static final int SCROLL_WHEEL = 22;
    static final int OTHER_MOUSE_DOWN = 25;
    static final int OTHER_MOUSE_UP = 26;
    static final int OTHER_MOUSE_DRAGGED = 27;

    // CGMouseButton
    static final int BUTTON_LEFT = 0;
    static final int BUTTON_RIGHT = 1;
    static final int BUTTON_CENTER = 2;

    // CGEventField
    static final int FIELD_CLICK_STATE = 1;
    static final int FIELD_DELTA_X = 4;
    static final int FIELD_DELTA_Y = 5;
    static final int FIELD_SCROLL_DELTA_AXIS_1 = 11;

    // CGEventFlags
    static final long FLAG_SHIFT = 0x00020000L;
    static final long FLAG_CONTROL = 0x00040000L;
    static final long FLAG_OPTION = 0x00080000L;
    static final long FLAG_COMMAND = 0x00100000L;

    /** kCGEventFlagMaskNumericPad: arrows carry it on a real Apple keyboard. */
    static final long FLAG_NUMERIC_PAD = 0x00200000L;

    /** kCGEventFlagMaskSecondaryFn: function keys, arrows, Home, End... carry it. */
    static final long FLAG_SECONDARY_FN = 0x00800000L;

    /** The four modifiers DRISS sets; the other flags (fn, keypad...) are macOS's own. */
    static final long FLAGS_MODIFIERS = FLAG_SHIFT | FLAG_CONTROL | FLAG_OPTION | FLAG_COMMAND;

    /**
     * What DRISS decides for every key: the modifiers, and fn and keypad, which macOS may
     * otherwise carry over from an arrow or a function key to the keys after it (seen, macOS
     * 14: after a right arrow, Command + V went with fn and did not paste).
     */
    static final long FLAGS_SET_BY_DRISS = FLAGS_MODIFIERS | FLAG_SECONDARY_FN | FLAG_NUMERIC_PAD;

    @Structure.FieldOrder({"x", "y"})
    public static class CGPoint extends Structure {

        public double x;
        public double y;

        public static class ByValue extends CGPoint implements Structure.ByValue {
        }
    }

    interface CoreGraphics extends Library {

        CoreGraphics INSTANCE = Native.load("CoreGraphics", CoreGraphics.class);

        Pointer CGEventSourceCreate(int pStateId);

        /** pKeyDown: 0 or 1 (a C bool). */
        Pointer CGEventCreateKeyboardEvent(Pointer pSource, short pVirtualKey, int pKeyDown);

        Pointer CGEventCreateMouseEvent(Pointer pSource, int pType, CGPoint.ByValue pPosition, int pButton);

        Pointer CGEventCreate(Pointer pSource);

        CGPoint.ByValue CGEventGetLocation(Pointer pEvent);

        void CGEventSetType(Pointer pEvent, int pType);

        long CGEventGetFlags(Pointer pEvent);

        void CGEventSetFlags(Pointer pEvent, long pFlags);

        void CGEventSetIntegerValueField(Pointer pEvent, int pField, long pValue);

        void CGEventPost(int pTap, Pointer pEvent);
    }

    interface ApplicationServices extends Library {

        ApplicationServices INSTANCE = Native.load("ApplicationServices", ApplicationServices.class);

        /** Accessibility permission granted to this process (a C bool, low byte). */
        byte AXIsProcessTrusted();
    }

    private MacEvents() {
    }

    /** Posts the event at the HID level, then releases it (it comes from a Create function). */
    static void post(Pointer pEvent) {
        if (pEvent == null) {
            return;
        }
        try {
            CoreGraphics.INSTANCE.CGEventPost(TAP_HID, pEvent);
        } finally {
            CoreFoundation.INSTANCE.CFRelease(new CoreFoundation.CFTypeRef(pEvent));
        }
    }

    /**
     * Without the Accessibility permission, macOS drops the posted events silently: said
     * once in the log at startup, where to grant it.
     */
    static void warnIfNotTrusted() {
        try {
            if (ApplicationServices.INSTANCE.AXIsProcessTrusted() == 0) {
                System.out.println("macOS: the Accessibility permission is missing, keys and mouse will"
                        + " do nothing -- System Settings > Privacy & Security > Accessibility: allow "
                        + (boolgasoft.driss.tools.MacSetup.isApp() ? "DRISS"
                                : "java (or the terminal it was started from), then restart the server")
                        + " (see https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/blob/main/docs/install-macos.md)");
            }
        } catch (Throwable e) {
            System.out.println("macOS: the Accessibility permission could not be checked: " + e);
        }
    }
}
