package boolgasoft.driss.ui;

import java.awt.AWTException;
import java.awt.Image;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BaseMultiResolutionImage;
import java.io.IOException;

import boolgasoft.driss.App;
import boolgasoft.driss.protocol.CommandConnection;
import boolgasoft.driss.tools.Environnment;
import boolgasoft.driss.tools.Environnment.OsFamily;

/**
 * The server's icon in the notification area: a double click opens its window.
 *
 * Under Linux, through GTK (GtkTrayIcon), which draws it at the size of the panel's slot;
 * elsewhere, or without GTK 3, Java's own tray icon.
 */
public class AppTrayIcon
{
    /** One of the two. */
    private GtkTrayIcon mGtkIcon;
    private TrayIcon mAwtIcon;

    public AppTrayIcon() throws AWTException, IOException
    {
        AppIcons.all();
        String lTooltip = App.getLongName() + " " + Texts.versionDetail();
        if (Environnment.getOsFamily() == OsFamily.LINUX) {
            mGtkIcon = GtkTrayIcon.create(AppIcons::at, App.getName(), lTooltip, App::showMenu);
        }
        if (mGtkIcon == null) {
            initAwtIcon(lTooltip);
        }
    }

    public void notifyConnection(CommandConnection connectionCommand)
    {
        // nothing shown for now
    }

    public void notifyProtocolProblem()
    {
        // nothing shown for now
    }

    /**
     * A newer version, in a notification of the icon (Java's tray icon: Windows, macOS); a
     * click on it opens the window, where "Install" is. Under GTK, the window says it alone.
     */
    public void notifyUpdate(String pVersion)
    {
        if (mAwtIcon != null) {
            mAwtIcon.displayMessage(Texts.format("update.trayTitle", pVersion), Texts.get("update.trayText"),
                    TrayIcon.MessageType.INFO);
        }
    }

    public void close()
    {
        if (mGtkIcon != null) {
            mGtkIcon.close();
        }
        if (mAwtIcon != null) {
            SystemTray.getSystemTray().remove(mAwtIcon);
        }
    }

    private void initAwtIcon(String pTooltip) throws AWTException
    {
        // Every size, Java picking the one nearest to the slot it draws: on Windows, 16 or 32
        // pixels as the display scale says, with the small sizes' own drawing.
        Image lImage = new BaseMultiResolutionImage(AppIcons.all().toArray(new Image[0]));
        mAwtIcon = new TrayIcon(lImage);
        mAwtIcon.setImageAutoSize(true);
        mAwtIcon.setToolTip(pTooltip);
        mAwtIcon.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    App.showMenu();
                }
            }
        });
        // a click on a notification of the icon (a newer version): the window
        mAwtIcon.addActionListener(e -> App.showMenu());
        SystemTray.getSystemTray().add(mAwtIcon);
    }
}
