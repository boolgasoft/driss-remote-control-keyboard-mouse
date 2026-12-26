# Installing the server on macOS

The DRISS server runs on the computer you want to drive. On macOS, it types and moves the mouse
through system events, which needs the **Accessibility** permission.

## With the app

**DRISS.app** brings its own Java: there is nothing to install first, and no Terminal command
to type. It has been tried on macOS 14, on an Intel Mac.

The screenshots below come from a Mac set to French: the windows are the same in every language,
their buttons at the same place.

### 1. Download

On the [Releases](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases)
page (the app on the phone must come from the same release), download the zip for your Mac.
Apple menu > **About This Mac** tells which:

- **Chip: Apple M1, M2…** (Apple silicon): `DRISS-server-<version>-macos-arm64.zip`. It is built
  for these Macs, but has not been tried on one yet;
- **Processor: … Intel …**: `DRISS-server-<version>-macos-x64.zip`.

Safari unpacks the zip by itself: **DRISS** appears in your **Downloads** folder. The first time,
it may ask whether to allow downloads from the site: **Allow**. Another browser leaves the zip:
double-click it in the Finder.

![DRISS in the Downloads folder](images/macos-downloads.png)

### 2. Move it into Applications

In the Finder, **drag DRISS** from *Downloads* to **Applications** (in the sidebar).

![DRISS in the Applications folder](images/macos-applications.png)

DRISS must run from *Applications*. Opened where it was downloaded, macOS runs it from a hidden,
read-only copy: DRISS then says *"DRISS must be in the Applications folder"* and sets nothing
up.

### 3. The first opening: "Open Anyway"

DRISS is signed, but not **notarized** by Apple (it takes a yearly fee that this free project
does not pay yet): macOS does not know it, and **blocks it the first time**. This is done once.

1. Double-click **DRISS** in *Applications*. macOS says that it **cannot be opened** because
   Apple cannot check it for malicious software. Click **OK** (on macOS 15: **Done**; not *Move
   to Trash*). **DRISS does not start at all**: this is expected. On some Macs this message does
   not even show.

   <img src="images/macos-gatekeeper-blocked.png" alt="DRISS cannot be opened: only OK" width="260">

2. Open **System Settings > Privacy & Security**, and scroll down to *Security*: *"DRISS" was
   blocked from use because it is not from an identified developer*. Click **Open Anyway**,
   then give your password (an administrator's).

   <img src="images/macos-open-anyway.png" alt="Privacy &amp; Security: Open Anyway" width="420">
   <img src="images/macos-open-anyway-password.png" alt="The administrator's password" width="220">

3. macOS shows the same message again, this time with an **Open** button: click it.

   <img src="images/macos-gatekeeper-open.png" alt="The same message, with Open" width="260">

DRISS then starts. Later openings ask nothing.

### 4. The first start

DRISS asks, in this order:

1. **Start DRISS each time you log in?** The usual answer is **Yes**. Change it later with the
   box *Start with the session* in its window.

   <img src="images/macos-session-question.png" alt="Start DRISS each time you log in?" width="380">

2. **The Accessibility permission.** The window of DRISS says *Waiting for macOS's Accessibility
   permission*, and macOS shows its own dialog: *"DRISS" would like to control this computer
   using accessibility features*. Click **Open System Settings**, then turn **DRISS** on in the
   list.

   ![The window of DRISS waiting, and the dialog of macOS](images/macos-accessibility-dialog.png)

   If that dialog was closed, the button **Open the settings** in the window of DRISS leads to
   the same list. Until then, DRISS **does not let the phone connect**: without this
   permission, macOS would silently drop everything it types.

   <img src="images/macos-waiting-accessibility.png" alt="Waiting for the Accessibility permission" width="340">

3. Once DRISS is turned on, its window shows **Listening** and the address to type in the app,
   within two seconds. If the **firewall** of macOS is on (System Settings > Network >
   Firewall), it asks then whether *"DRISS.app"* may accept incoming network connections:
   **Allow**.

   <img src="images/macos-listening.png" alt="Listening, with the address" width="340">
   <img src="images/macos-firewall.png" alt="The firewall: Allow" width="240">

Its icon is in the **menu bar**: a double click opens its window. **Closing that window stops
the server** (it asks first); open DRISS from *Applications* to start it again, its window
shown. Started when you log in, DRISS stays in the menu bar, without its window. It has no icon
in the Dock.

### What it sets up

For those who want to know, or to check. Nothing outside your user account, and no password
asked by DRISS itself:

- `~/Library/LaunchAgents/boolgasoft.driss.plist`, when it starts with the session (the box in
  its window writes or removes it);
- **DRISS** in *Privacy & Security > Accessibility*, and in the firewall's list if it is on;
- its settings (port), in your user account;
- `~/Library/Application Support/DRISS`: the computer's key and the paired devices, for your
  account only (see [Security](security.md#where-the-keys-are)).

A server installed earlier from the zip, started with the session by
`~/Library/LaunchAgents/drissserver.plist`, is stopped and that file removed: the app takes its
place. The **java** entry you gave the Accessibility permission to can then be removed from the
list.

### Updates

The server checks GitHub for a newer release, at startup then once a day (untick **Check for
updates** in its window to be told nothing). When there is one, its window offers **Install**,
then asks to confirm:

<img src="images/macos-update-available.png" alt="Version 2.3 available: Install" width="340">
<img src="images/macos-update-confirm.png" alt="Install version 2.3?" width="340">

1. it downloads the new zip and checks its **signature**: only a release signed by DRISS's
   authors is installed;
2. it checks that the new app is signed by the same authors as the one running;
3. it puts the new app in place of the former one, then starts again by itself, in a few
   seconds.

**macOS asks nothing again**: neither *Open Anyway*, nor the Accessibility permission, nor the
firewall. They follow the app's signature, which stays the same from one version to the next.

The **Install** button needs a user who may change *Applications* (an administrator, the usual
case on a personal Mac). Otherwise the window offers **View**, the release's page: download the
new zip and drag the new DRISS into *Applications*, replacing the former one, as in sections
1 and 2.

### Uninstalling

1. In the window of DRISS, click **Uninstall DRISS**, then confirm: it removes the start with
   the session, the computer's key and the paired devices, and its settings, then puts DRISS in
   the Trash and stops.
2. If you like, remove DRISS from *Privacy & Security > Accessibility* (select it, then **−**),
   and from the firewall's list (System Settings > Network > Firewall > Options…).

macOS tells no program when its app is dragged to the Trash: done that way, DRISS leaves
`~/Library/LaunchAgents/boolgasoft.driss.plist` and `~/Library/Application Support/DRISS`
behind; remove them by hand.

## Without the app

The zip `driss-server-<version>.zip` runs on any Mac with Java, started from Terminal. No
updates in one tap: the server's window shows a new release, and a link to its page. The app
above is simpler; this way stays for those who prefer it.

### 1. Java

The server needs **Java 17 or later**. Check, in Terminal:

```bash
java -version
```

If the command offers to install Java, or says a version below 17, install a recent Java, for
example [Eclipse Temurin](https://adoptium.net/) (the `.pkg` installer, JRE or JDK).

### 2. The server

Download `driss-server-<version>.zip` from the
[Releases](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases) page, then
unpack it (a double click on the zip in the Finder) and move the folder where you like, for
example into your home folder, renamed `driss`.

Keep the folder as it is: `driss.jar` needs `lib/` next to it.

### 3. Start the server

In Terminal:

```bash
java -jar ~/driss/driss.jar
```

Its window shows the address to type in the app. Closing that window stops the server; its icon,
in the **menu bar**, opens it again (a double click).

### 4. The Accessibility permission

Without it, macOS **silently drops** what the server types and the mouse moves; the server's
log (button **Log** in its window) says the permission is missing.

Open **System Settings > Privacy & Security > Accessibility**, and allow the application that
starts the server: **Terminal** when you start it from Terminal, **java** when it starts on its
own (see below). If it is not in the list, add it with the **+** button. Then restart the
server.

**Where java is**: not `/usr/bin/java`, which only launches it, but the one inside the installed
Java. Terminal gives its path:

```bash
echo "$(/usr/libexec/java_home)/bin/java"
```

It depends on how Java was installed, for example:

- `/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home/bin/java` (Temurin installer);
- `/usr/local/Cellar/openjdk@17/17.0.12/libexec/openjdk.jdk/Contents/Home/bin/java` (Homebrew;
  `/opt/homebrew/Cellar/…` on Apple silicon).

The **+** button's window hides these folders. Two ways to reach it:

- the simplest: open its folder in the Finder, then **drag `java`** from there into the
  Accessibility list:
  ```bash
  open "$(/usr/libexec/java_home)/bin"
  ```
- or, in the window of the **+** button, press **Cmd + Shift + G**, paste the path, then
  **Open**.

If the firewall of macOS is on, allow incoming connections for **java** too.

### 5. Start it with the session

**Copy the block below whole, and paste it into Terminal**: the commands write the file
themselves. Do not type or paste its lines into the file with an editor: Terminal replaces
`$HOME` and `$(/usr/libexec/java_home)` by full paths as it writes the file; macOS, which reads
it at login, does not.

```bash
mkdir -p ~/Library/LaunchAgents
cat > ~/Library/LaunchAgents/drissserver.plist <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>Label</key>
    <string>drissserver</string>
    <key>ProgramArguments</key>
    <array>
        <string>$(/usr/libexec/java_home)/bin/java</string>
        <string>-jar</string>
        <string>$HOME/driss/driss.jar</string>
        <string>--hidden</string>
    </array>
    <key>RunAtLoad</key>
    <true/>
</dict>
</plist>
EOF
launchctl load ~/Library/LaunchAgents/drissserver.plist
```

`launchctl load` starts it once; it starts at each login afterwards, without its window
(`--hidden`).

Check: `grep -A2 ProgramArguments ~/Library/LaunchAgents/drissserver.plist` shows full paths,
without `$`, such as

```
        <string>/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home/bin/java</string>
```

Started this way, the server runs as that **java**: give it the Accessibility permission, at
the same path (see *Where java is* above). To stop starting it: `launchctl unload` with the
same path, then delete the file.

**After an update of Java**, its path may change (it holds the version number, with Homebrew for
instance): the server then no longer starts. Run `launchctl unload` as above, run the block
again, and give the new **java** the Accessibility permission.

Start it only once: a second server finds its port taken and says so in its window
("Port 64788 unavailable").

## On a Mac

- The phone shows **⌘** in place of Ctrl in its bottom row, when the server runs on a Mac.
- macOS keeps **F11** for itself (Show Desktop): it never reaches the application.
- Macs have no **Insert** key: the phone's Insert does nothing there.
- **The input source**: when you switch it on the Mac, the phone offers the matching keyboard.

Something does not work: see [Troubleshooting](troubleshooting.md).
