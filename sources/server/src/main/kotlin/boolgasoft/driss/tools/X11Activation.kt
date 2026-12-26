package boolgasoft.driss.tools

import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.platform.unix.X11
import java.awt.Toolkit
import java.awt.Window

/**
 * Linux under X11 (XWayland included): brings a window to the front through the window
 * manager. GNOME keeps a background process from taking the focus: shown again, the server's
 * window stayed behind, or GNOME said "DRISS is ready" instead. The _NET_ACTIVE_WINDOW request,
 * sent as a taskbar sends it (source 2, a pager), is honoured (as wmctrl -a).
 */
object X11Activation {

    /** The source of the request, in _NET_ACTIVE_WINDOW: a pager or a taskbar. */
    private const val SOURCE_PAGER = 2L

    @JvmStatic
    fun activate(window: Window) {
        if (Environnment.getOsFamily() != Environnment.OsFamily.LINUX
            || Toolkit.getDefaultToolkit().javaClass.name != "sun.awt.X11.XToolkit") {
            return
        }
        try {
            val lId = Native.getComponentID(window)
            if (lId == 0L) {
                return
            }
            val lX = X11.INSTANCE
            val lDisplay = lX.XOpenDisplay(null) ?: return
            try {
                val lEvent = X11.XEvent()
                lEvent.setType(X11.XClientMessageEvent::class.java)
                val lMessage = lEvent.xclient
                lMessage.type = X11.ClientMessage
                lMessage.send_event = 1
                lMessage.display = lDisplay
                lMessage.window = X11.Window(lId)
                lMessage.message_type = lX.XInternAtom(lDisplay, "_NET_ACTIVE_WINDOW", false)
                lMessage.format = 32
                lMessage.data.setType(Array<NativeLong>::class.java)
                lMessage.data.l[0] = NativeLong(SOURCE_PAGER)
                lMessage.data.l[1] = NativeLong(0)     // CurrentTime
                lMessage.data.l[2] = NativeLong(0)
                lEvent.write()
                lX.XSendEvent(lDisplay, lX.XDefaultRootWindow(lDisplay), 0,
                    NativeLong((X11.SubstructureRedirectMask or X11.SubstructureNotifyMask).toLong()), lEvent)
                lX.XFlush(lDisplay)
            } finally {
                lX.XCloseDisplay(lDisplay)
            }
        } catch (e: Throwable) {
            System.err.println("window not brought to the front through X11: $e")
        }
    }
}
