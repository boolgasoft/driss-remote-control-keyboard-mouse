# Building DRISS

One Gradle build for the whole repository: the Android app, the server, and what they share.
Everything runs from its root (where `settings.gradle.kts` is).

| Gradle module | Folder | Contents | Platforms |
|---|---|---|---|
| `:protocol` | `sources/protocol/` | the DRISS protocol, shared by the app and the server | Kotlin Multiplatform, `jvm()` target |
| `:driss-core` | `sources/client/core/` | the app's logic, without Android | Kotlin Multiplatform, `jvm()` target |
| `:app` | `sources/client/app/` | the Android app: activities, views, resources | Android |
| `:server` | `sources/server/` | the server: Java, Swing, JNA | JVM (Java 17) |

`:app` depends on `:driss-core`, which depends on `:protocol` and on the keyboard, Funcboard
(see [Funcboard](#funcboard)); `:server` depends on `:protocol`. The Kotlin Multiplatform
modules keep their code in `src/commonMain`, and what only exists on the JVM (the socket) in
`src/jvmMain`.

## Requirements

- **Android Studio Panda 4 (2025.3.4)** or later.
- Android platform **37** (`compileSdk` and `targetSdk` 37, `minSdk` 23: Android 6.0).
- Gradle comes with the wrapper (9.4.1, Android Gradle Plugin 9.2.1). It runs on a **JDK 21**
  (`gradle/gradle-daemon-jvm.properties`) and downloads one if none is found: nothing to set,
  from Android Studio or from a terminal.
- `local.properties` (the path of the Android SDK) is not versioned: Android Studio creates it
  when it opens the project. Otherwise, create it at the root:

  ```properties
  sdk.dir=/path/to/Android/Sdk
  ```

  On Windows, write the path with forward slashes (`C:/Users/<you>/AppData/Local/Android/Sdk`):
  a backslash is an escape character in a `.properties` file.

Kotlin, JNA and the other libraries come from Maven Central through Gradle.

## Build

```bash
./gradlew buildAll          # compiles everything, runs the tests and lint
./gradlew packageAllDebug   # build/dist/: what installs on a machine
```

`packageAllDebug` fills `build/dist/`, at the root of the repository:

- `server/`: `driss.jar` and `lib/`, the folder to copy to a computer;
- `client/`: the debug APK, its version in its name (`driss-<version>-debug.apk`).

It does not run the tests: `buildAll` first.

On Windows, `gradlew.bat` instead of `./gradlew`, or `./gradlew` from Git Bash.

### Android Studio

**Open the root of the repository**, never a subfolder (`sources/server/`…): Android Studio
would make it a project of its own.

In the Gradle window (the elephant icon, on the right), **DRISS → Tasks → all projects** holds
`buildAll` and `packageAllDebug`. If the tasks do not show, tick *Settings → Experimental →
Configure all Gradle tasks during Gradle Sync*, then sync again.

| To… | In the Gradle window |
|---|---|
| install the app | ▶, run configuration `app` |
| build and check the app | **app → Tasks → build → build** (lint included, which ▶ skips) |
| build the server | **server → Tasks → distribution → dist** |
| run or debug the server | **server → Tasks → application → run** |
| run the JVM tests | **protocol**, **driss-core → Tasks → verification → jvmTest** |

## Tests

The shared modules are tested on the JVM, without a phone or an emulator:

```bash
./gradlew :protocol:jvmTest :driss-core:jvmTest
```

- `ProtocolReferenceTest` compares the bytes of each message with a reference recorded from
  the earlier Java implementation of the protocol.
- `CoverageReferenceTest` compares, for each layout Funcboard publishes, what the remote
  computer can type of it with its reference. The text produced stays in
  `sources/client/core/build/`, to see what differs.

⚠️ An **intended change** to a layout, in Funcboard, changes its coverage line: regenerate it,
after checking the change is the one expected. The keyboard's own tests are in Funcboard.

## Android app

```bash
./gradlew :app:assembleDebug
```

The APK is `sources/client/app/build/outputs/apk/debug/boolgasoft.driss-debug.apk`. To install
it on a phone connected by USB (USB debugging on), with `adb` from the Android SDK
(`platform-tools/`):

```bash
adb devices                 # the phone must be listed as "device"
adb install -r sources/client/app/build/outputs/apk/debug/boolgasoft.driss-debug.apk
```

## Server

The server calls the system through **JNA**: nothing native to compile, every architecture JNA
supports (Raspberry Pi included).

| System | Keyboard and mouse |
|---|---|
| Windows | `SendInput`, the keyboard in scancodes |
| macOS | Quartz events (needs the Accessibility permission) |
| Linux | uinput (`/dev/uinput`, see below) |

### Build

```bash
./gradlew :server:dist
```

The result is in `sources/server/build/dist/`:

- `driss.jar`: the server, the shared protocol included;
- `lib/`: the libraries it uses (JNA, FlatLaf, Bouncy Castle, the Kotlin standard library). The jar's manifest finds
  them through a relative `Class-Path`: **keep `lib/` next to `driss.jar`** when copying.

The server is compiled with `release 17`, whatever the JDK: it runs on **Java 17 or later**,
and a method that appeared after Java 17 is refused at compile time.

### Run

```bash
cd sources/server/build/dist
java -jar driss.jar
```

`java -version` must say 17 or later; an older Java refuses the jar
(`UnsupportedClassVersionError`). During development, `./gradlew :server:run` runs it without
the jar.

At startup the server listens on port **64788**; the first device that connects pairs with the
code it shows (see [Security](docs/security.md)). Its output goes to its log,
which its window shows (**Log**), and which is written to `<temp>/driss-<user>/driss.log`
(`%TEMP%\driss-<user>` on Windows).

### Linux: access to `/dev/uinput`

The server types and moves the mouse through `/dev/uinput`, which only root can open by default.
Without access, it types nothing and its log says so. A udev rule and a group of its own, then
restart the computer:

```bash
echo uinput | sudo tee /etc/modules-load.d/uinput.conf
echo 'KERNEL=="uinput", SUBSYSTEM=="misc", GROUP="uinput", MODE="0660", OPTIONS+="static_node=uinput"' | sudo tee /etc/udev/rules.d/99-uinput.rules
sudo groupadd -f uinput && sudo usermod -aG uinput "$USER"
```

Check: `ls -l /dev/uinput` gives `crw-rw---- root uinput`, and `id` lists `uinput`. What these
lines do, and the pitfalls: [Installing on Linux](docs/install-linux.md).

## Release

```bash
./gradlew updateCaCertificates   # the authorities the app brings to Android 6 and 7; commit the change
./gradlew packageAllRelease
```

It fills `build/dist-release/` with what a GitHub release offers:

- `driss-<version>.apk`, the release APK;
- `driss-server-<version>.zip`: `driss.jar`, `lib/`, `LICENSE`, `NOTICE` and `THIRD-PARTY.txt`.

The APK is signed when `local.properties` names the key:

```properties
drissKeystore=/path/to/release.p12
drissKeystorePassword=…
drissKeyAlias=…
drissKeyPassword=…
```

Without them, the APK is built unsigned (`driss-<version>-unsigned.apk`): everything else builds
the same.

## Funcboard

The keyboard, Funcboard, is a repository of its own
([boolgasoft/funcboard-android-keyboard-library](https://github.com/boolgasoft/funcboard-android-keyboard-library)).
DRISS depends on its **published version**, built by JitPack. With its sources cloned **next
to** this repository, in a folder named `funcboard`, Gradle builds them instead (*included
build*): a change to the keyboard shows at once in DRISS, nothing to publish, and Android
Studio shows both in the same window.

```
driss/        ← this repository
funcboard/    ← optional: github.com/boolgasoft/funcboard-android-keyboard-library
```

The folder must be named `funcboard`: give the name to `git clone`, which would otherwise use
the repository's. The name of DRISS's own folder does not matter.

```
git clone https://github.com/boolgasoft/driss-remote-control-keyboard-mouse driss
git clone https://github.com/boolgasoft/funcboard-android-keyboard-library funcboard
```

Two options build as someone who cloned DRISS alone:

- `-Pfuncboard.published=true` ignores the `funcboard` folder next to it;
- `-Pfuncboard.mavenLocal=true` also takes Funcboard from the local Maven repository (after
  `./gradlew publishToMavenLocal` in `funcboard/`), to check the published form before JitPack
  has it.

## Version

The version is set in `gradle.properties`, read by the app and the server alike. Changing it:
see [`CONTRIBUTING.md`](CONTRIBUTING.md).
