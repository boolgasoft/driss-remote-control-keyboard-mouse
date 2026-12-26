import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.util.Base64
import java.util.Properties

// The DRISS server (Java, Swing, JNA), built by Gradle. It speaks the shared
// protocol module. Classes for Java 17 and its API only: Debian 12 ships OpenJDK 17.
plugins {
    java
    // the server's new code is in Kotlin, next to its Java (Kotlin's library is already in
    // lib/, for the protocol)
    id("org.jetbrains.kotlin.jvm")
    // :server:run, to run and debug the server from the IDE (Android Studio, Gradle window).
    application
}

// Java 17 class files and API, as the Java below
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        freeCompilerArgs.add("-Xjdk-release=17")
    }
}

application {
    mainClass.set("boolgasoft.driss.App")
    // as the jar's manifest (Add-Opens): the application's name under X11, see ServerParams
    applicationDefaultJvmArgs = listOf("--add-opens=java.desktop/sun.awt.X11=ALL-UNNAMED")
}

// The version, from gradle.properties (driss.release, driss.build, driss.protocolMin,
// driss.protocolMax), the app's too: written into BuildVersion.java, generated at build time.
val buildVersion by tasks.registering {
    val lValues = listOf("release", "build", "protocolMin", "protocolMax")
        .map { providers.gradleProperty("driss.$it").get().toInt() }
    val lDir = layout.buildDirectory.dir("generated/version")
    inputs.property("values", lValues)
    outputs.dir(lDir)
    doLast {
        val lFile = lDir.get().file("boolgasoft/driss/BuildVersion.java").asFile
        lFile.parentFile.mkdirs()
        lFile.writeText("""
            |package boolgasoft.driss;
            |
            |/** Generated from gradle.properties at build time: do not edit. */
            |final class BuildVersion {
            |    static final int RELEASE = ${lValues[0]};
            |    static final int BUILD = ${lValues[1]};
            |    static final int PROTOCOL_MIN = ${lValues[2]};
            |    static final int PROTOCOL_MAX = ${lValues[3]};
            |
            |    private BuildVersion() {
            |    }
            |}
            |""".trimMargin(), Charsets.UTF_8)
    }
}
sourceSets.main {
    java.srcDir(buildVersion)
}

// Any JDK from 17 compiles: release 17 keeps the API and the class files at Java 17.
tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
    options.encoding = "UTF-8"
}

dependencies {
    implementation(project(":protocol"))
    implementation("net.java.dev.jna:jna:5.19.1")
    implementation("net.java.dev.jna:jna-platform:5.19.1")
    // the look of the windows (Swing), in the colours of the graphite skin
    implementation("com.formdev:flatlaf:3.5.4")
    // the machine key's self-signed certificate (the JDK has no public API to make one)
    implementation("org.bouncycastle:bcpkix-jdk18on:1.87")
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}

// driss.jar runs with "java -jar driss.jar". DRISS's own code is all inside it, the shared
// protocol included: from one version to the next, only driss.jar changes. lib/ next to it
// holds the third-party libraries (JNA, FlatLaf, Kotlin's), which change only when upgraded.
val protocolJar = project(":protocol").tasks.named("jvmJar")
val thirdParty = configurations.runtimeClasspath.map { lClasspath ->
    lClasspath.filter { !it.name.startsWith("protocol") }
}

tasks.jar {
    archiveFileName.set("driss.jar")
    dependsOn(protocolJar)
    from(protocolJar.map { lTask -> lTask.outputs.files.map { zipTree(it) } }) {
        exclude("META-INF/**")
    }
    manifest {
        attributes(
            "Main-Class" to "boolgasoft.driss.App",
            // the application's name under X11 (WM_CLASS), set by ServerParams.installLook()
            "Add-Opens" to "java.desktop/sun.awt.X11",
            "Class-Path" to thirdParty.map { lLibs -> lLibs.joinToString(" ") { "lib/${it.name}" } },
        )
    }
}

/** build/dist/: driss.jar and lib/, what is copied to a machine to run the server. */
val dist by tasks.registering(Sync::class) {
    group = "distribution"
    description = "Puts driss.jar and the third-party libraries (lib/) in build/dist."
    from(tasks.jar)
    into(layout.buildDirectory.dir("dist"))
    into("lib") {
        from(thirdParty)
    }
}

/**
 * build/third-party/THIRD-PARTY.txt: the libraries of lib/, their version and their license,
 * read from their POMs, so that the list follows the real dependencies. A library without a
 * known license stops the build rather than leave the file incomplete.
 */
val thirdPartyNotice by tasks.registering {
    group = "distribution"
    description = "Writes THIRD-PARTY.txt: the libraries of lib/ and their licenses."
    val lOut = layout.buildDirectory.file("third-party/THIRD-PARTY.txt")
    inputs.files(configurations.runtimeClasspath)
    outputs.file(lOut)
    doLast {
        // the libraries, not DRISS's own protocol module
        val lModules = configurations.runtimeClasspath.get().incoming.resolutionResult.allComponents
            .map { it.id }.filterIsInstance<org.gradle.api.artifacts.component.ModuleComponentIdentifier>()
            .sortedBy { "${it.group}:${it.module}" }
        val lPoms = configurations.detachedConfiguration(
            *lModules.map { dependencies.create("${it.group}:${it.module}:${it.version}@pom") }.toTypedArray())
        lPoms.isTransitive = false
        val lPomFiles = lPoms.resolve().associateBy { it.name }
        // JNA offers two licenses: DRISS takes the Apache one
        val lChosen = mapOf(
            "net.java.dev.jna" to "Apache License 2.0 (JNA is dual-licensed, LGPL 2.1 or Apache " +
                "License 2.0: used here under the Apache License 2.0)")
        val lText = StringBuilder()
        lText.appendLine("DRISS server: the third-party libraries in lib/")
        lText.appendLine("All are distributed under the terms of the licenses below.")
        lText.appendLine()
        lText.appendLine("The installed server also carries its own Java runtime (runtime/), built from")
        lText.appendLine("OpenJDK (Eclipse Temurin): GNU General Public License v2 with the Classpath")
        lText.appendLine("Exception. Its licenses and notices are in runtime/legal/.")
        for (lModule in lModules) {
            val lPom = lPomFiles["${lModule.module}-${lModule.version}.pom"]
                ?: throw GradleException("no POM for ${lModule.displayName}")
            val lDoc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(lPom)
            val lLicenses = lDoc.getElementsByTagName("license").let { lList ->
                (0 until lList.length).map { lIndex ->
                    val lNode = lList.item(lIndex) as org.w3c.dom.Element
                    lNode.getElementsByTagName("name").item(0)?.textContent?.trim().orEmpty()
                }.filter { it.isNotEmpty() }
            }
            val lLicense = lChosen[lModule.group] ?: lLicenses.joinToString(" / ").ifEmpty {
                throw GradleException("no license in the POM of ${lModule.displayName}")
            }
            // the project's own URL: the first <url>, the one of <project>
            val lUrl = lDoc.documentElement.getElementsByTagName("url").let { lList ->
                (0 until lList.length).map { lList.item(it) }
                    .firstOrNull { it.parentNode == lDoc.documentElement }?.textContent?.trim()
            }
            lText.appendLine()
            lText.appendLine("${lModule.group}:${lModule.module} ${lModule.version}")
            if (!lUrl.isNullOrEmpty()) {
                lText.appendLine("  $lUrl")
            }
            lText.appendLine("  License: $lLicense")
        }
        lOut.get().asFile.apply { parentFile.mkdirs() }.writeText(lText.toString(), Charsets.UTF_8)
    }
}

// ---------------------------------------------------------------------------------------------
// The installed server: a program of its own, with its own Java (jpackage). The firewall then
// allows DRISS, not every Java program; nothing to install first, no javaw to choose.
// jpackage only builds for the system it runs on: each package is built on its own system.

/** The public version, release.build ("2.1"): the program's version and the packages' names. */
val publicVersion = listOf("release", "build")
    .joinToString(".") { providers.gradleProperty("driss.$it").get() }

/** The whole version ("2.4.7.7"), for the properties of the Windows files: they hold four numbers. */
val fullVersion = listOf("release", "build", "protocolMin", "protocolMax")
    .joinToString(".") { providers.gradleProperty("driss.$it").get() }

private val osName = System.getProperty("os.name").lowercase()
private val onWindows = osName.startsWith("windows")
private val onMac = osName.startsWith("mac")

/** The JDK tools come from a JDK 21: its runtime, reduced by jlink, is the one installed. */
val packagingJdk = javaToolchains.launcherFor {
    languageVersion.set(JavaLanguageVersion.of(21))
}.map { it.metadata.installationPath }

/**
 * The Java modules the server needs, from jdeps on driss.jar and lib/ (java.base, java.desktop,
 * java.logging, java.prefs), plus java.net.http (the check for a new version) and jdk.crypto.ec
 * (TLS with GitHub, the Ed25519 signature of the packages).
 */
val runtimeModules = listOf(
    "java.base", "java.desktop", "java.logging", "java.prefs", "java.net.http", "jdk.crypto.ec",
)

/** build/jpackage/DRISS: the program with its Java (DRISS.exe, app/, runtime/ on Windows). */
val appImage by tasks.registering(Exec::class) {
    group = "distribution"
    description = "Builds the server as a program of its own, with its Java (jpackage), in build/jpackage."
    dependsOn(dist)
    val lInput = layout.buildDirectory.dir("dist")
    val lDest = layout.buildDirectory.dir("jpackage")
    val lJdk = packagingJdk
    val lIcon = when {
        onWindows -> file("packaging/windows/driss.ico")
        onMac -> file("packaging/macos/driss.icns")
        // lib/DRISS.png in the image: the icon of the menu entry
        else -> file("packaging/linux/driss.png")
    }
    inputs.dir(lInput)
    // macOS takes three numbers at most, Linux shows none
    val lVersion = if (onWindows) fullVersion else publicVersion
    inputs.property("version", lVersion)
    lIcon?.let { inputs.file(it) }
    outputs.dir(lDest)
    doFirst {
        // jpackage refuses to write over an earlier image
        lDest.get().asFile.deleteRecursively()
        executable = lJdk.get().file("bin/jpackage" + if (onWindows) ".exe" else "").asFile.path
    }
    args(
        "--type", "app-image",
        "--name", "DRISS",
        "--app-version", lVersion,
        "--vendor", "Boolgasoft",
        "--description", "DRISS server",
        "--input", lInput.get().asFile.path,
        "--main-jar", "driss.jar",
        "--main-class", "boolgasoft.driss.App",
        "--add-modules", runtimeModules.joinToString(","),
        "--jlink-options", "--strip-debug --no-header-files --no-man-pages --strip-native-commands",
        "--dest", lDest.get().asFile.path,
    )
    lIcon?.let { args("--icon", it.path) }
    if (onMac) {
        // The identifier is part of the app's designated requirement, to which macOS ties the
        // Accessibility permission: it must never change (see macApp).
        args("--mac-package-identifier", "boolgasoft.driss", "--mac-package-name", "DRISS")
        // The app replaces itself (MacUpdate): processes started without jspawnhelper, which is
        // inside the app, away once swapped (posix_spawn then fails). Read at the first process.
        args("--java-options", "-Djdk.lang.Process.launchMechanism=FORK")
    }
    if (!onWindows && !onMac) {
        // the application's name under X11, see ServerParams (the jar's manifest only counts
        // for "java -jar")
        args("--java-options", "--add-opens=java.desktop/sun.awt.X11=ALL-UNNAMED")
    }
}

/**
 * ISCC.exe, Inno Setup's compiler: the property innosetup.iscc (gradle.properties of the user,
 * or -P), else where Inno Setup 6 installs, for the user or for all.
 */
fun findIscc(): String {
    providers.gradleProperty("innosetup.iscc").orNull?.let { return it }
    val lCandidates = listOfNotNull(
        System.getenv("LOCALAPPDATA")?.let { "$it/Programs/Inno Setup 6/ISCC.exe" },
        System.getenv("ProgramFiles(x86)")?.let { "$it/Inno Setup 6/ISCC.exe" },
        System.getenv("ProgramFiles")?.let { "$it/Inno Setup 6/ISCC.exe" },
    )
    return lCandidates.firstOrNull { File(it).isFile }
        ?: throw GradleException("Inno Setup 6 not found: install it, or give the path of ISCC.exe " +
            "with -Pinnosetup.iscc=…")
}

/** build/installer/DRISS-server-<version>-setup-win64.exe: the Windows installer (Inno Setup). */
val windowsInstaller by tasks.registering(Exec::class) {
    group = "distribution"
    description = "Builds the Windows installer (Inno Setup) in build/installer."
    onlyIf("Windows only") { onWindows }
    dependsOn(appImage, thirdPartyNotice)
    val lScript = file("packaging/windows/driss.iss")
    val lImage = layout.buildDirectory.dir("jpackage/DRISS")
    val lNotice = layout.buildDirectory.file("third-party/THIRD-PARTY.txt")
    val lOut = layout.buildDirectory.dir("installer")
    val lLicense = rootProject.file("LICENSE")
    val lNoticeRoot = rootProject.file("NOTICE")
    inputs.file(lScript)
    inputs.dir(lImage)
    inputs.files(lNotice, lLicense, lNoticeRoot)
    inputs.files(fileTree("packaging/windows") { include("*.ico", "*.png") })
    outputs.dir(lOut)
    doFirst {
        lOut.get().asFile.deleteRecursively()
        executable = findIscc()
    }
    args(
        "/Q",
        "/DAppVersion=$publicVersion",
        "/DFullVersion=$fullVersion",
        "/DAppImage=${lImage.get().asFile.path}",
        "/DLicenseFile=${lLicense.path}",
        "/DNoticeFile=${lNoticeRoot.path}",
        "/DThirdPartyFile=${lNotice.get().asFile.path}",
        "/O${lOut.get().asFile.path}",
        lScript.path,
    )
}

// ---------------------------------------------------------------------------------------------
// The signature of the server packages: Ed25519, by our own key, which the server checks before
// it installs an update (PackageSignature.kt, same format: the file's name, a line feed, then
// its bytes; <file>.sig holds the signature in Base64). The key comes from local.properties, at
// the root of the repository, on the computer of the person who publishes
// (drissUpdateKeystore, drissUpdateKeystorePassword): a PKCS12 keystore with the alias
// driss-update. The CI holds no secret: packages are signed here, before going to a Release.

/** x64 or arm64: the processor this build runs on, as the package names it. */
private val packageArch = when (System.getProperty("os.arch")) {
    "amd64", "x86_64" -> "x64"
    "aarch64", "arm64" -> "arm64"
    else -> System.getProperty("os.arch")
}

/**
 * build/installer/DRISS-server-<version>-linux-<arch>.run: the Linux installer, a shell script
 * followed by the program (packaging/linux/make-run.sh), run as `sudo sh <file>`.
 */
val linuxInstaller by tasks.registering(Exec::class) {
    group = "distribution"
    description = "Builds the Linux installer (.run) in build/installer."
    onlyIf("Linux only") { !onWindows && !onMac }
    dependsOn(appImage)
    val lImage = layout.buildDirectory.dir("jpackage/DRISS")
    val lPackaging = file("packaging/linux")
    val lOut = layout.buildDirectory.dir("installer")
    inputs.dir(lImage)
    inputs.files(fileTree(lPackaging))
    outputs.dir(lOut)
    doFirst {
        lOut.get().asFile.deleteRecursively()
    }
    commandLine(
        "sh", File(lPackaging, "make-run.sh").path,
        lImage.get().asFile.path, lPackaging.path, publicVersion, packageArch,
        lOut.get().file("DRISS-server-$publicVersion-linux-$packageArch.run").asFile.path,
    )
}

/**
 * build/installer/DRISS-server-<version>-macos-<arch>.zip: DRISS.app, an app of the menu bar
 * (LSUIElement), zipped by ditto, to be dragged into Applications (packaging/macos/make-zip.sh).
 * Signed ad hoc only: before a Release, it is signed again here with our self-signed
 * certificate, always the same one, so that macOS keeps the Accessibility permission across
 * updates (signMacApps).
 */
val macApp by tasks.registering(Exec::class) {
    group = "distribution"
    description = "Zips DRISS.app (macOS) in build/installer."
    onlyIf("macOS only") { onMac }
    dependsOn(appImage)
    val lApp = layout.buildDirectory.dir("jpackage/DRISS.app")
    val lScript = file("packaging/macos/make-zip.sh")
    val lOut = layout.buildDirectory.dir("installer")
    inputs.dir(lApp)
    inputs.file(lScript)
    outputs.dir(lOut)
    doFirst {
        lOut.get().asFile.deleteRecursively()
        lOut.get().asFile.mkdirs()
    }
    commandLine(
        "sh", lScript.path, lApp.get().asFile.path,
        lOut.get().file("DRISS-server-$publicVersion-macos-$packageArch.zip").asFile.path,
    )
}

/** Signs every package in build/installer (or in -PpackagesDir=…): writes <file>.sig. */
/**
 * The hash of our macOS signing certificate, as the designated requirement of DRISS.app names it
 * (certificate root = H"..."): macOS ties the Accessibility permission to it. Another
 * certificate would make every Mac lose that permission at the next update: signMacApps
 * refuses to sign with one.
 */
private val macCertificateRoot = "c3c482f6a02b3a94c2415f86ffa800c08333822b"

/**
 * Signs DRISS.app, in each DRISS-server-<version>-macos-<arch>.zip of build/installer (or of
 * -PpackagesDir=…), with our self-signed certificate (packaging/macos/sign-app.sh, rcodesign).
 * From local.properties: drissRcodesign (rcodesign for Linux), drissMacosCertificate (.p12),
 * drissMacosCertificatePassword. On Windows, through WSL: the zip cannot be unpacked on
 * Windows without losing the app's symbolic links and modes. Run by signServerPackages first.
 */
val signMacApps by tasks.registering {
    group = "distribution"
    description = "Signs DRISS.app in the macOS zips (rcodesign, certificate from local.properties)."
    doLast {
        val lDir = providers.gradleProperty("packagesDir").map { file(it) }
            .getOrElse(layout.buildDirectory.dir("installer").get().asFile)
        val lZips = lDir.listFiles { lFile ->
            lFile.isFile && Regex("""DRISS-server-[\d.]+-macos-.+\.zip""").matches(lFile.name)
        }.orEmpty()
        if (lZips.isEmpty()) return@doLast
        val lLocal = Properties().apply {
            val lFile = rootProject.file("local.properties")
            if (lFile.isFile) lFile.inputStream().use { load(it) }
        }
        fun local(aName: String) = lLocal.getProperty(aName)
            ?: throw GradleException("no $aName in local.properties")
        val lRcodesign = file(local("drissRcodesign"))
        val lCertificate = file(local("drissMacosCertificate"))
        val lPassword = local("drissMacosCertificatePassword")
        val lScript = file("packaging/macos/sign-app.sh")
        // C:\a\b -> /mnt/c/a/b, for WSL
        fun linuxPath(aFile: File): String = if (!onWindows) aFile.absolutePath else
            "/mnt/" + aFile.absolutePath[0].lowercaseChar() + aFile.absolutePath.substring(2).replace('\\', '/')
        for (lZip in lZips) {
            val lCommand = listOf(
                "sh", linuxPath(lScript), linuxPath(lRcodesign), linuxPath(lCertificate),
                macCertificateRoot, linuxPath(lZip),
            )
            val lProcess = ProcessBuilder(if (onWindows) listOf("wsl.exe", "--exec") + lCommand else lCommand)
                .inheritIO()
                .apply {
                    environment()["DRISS_P12_PASSWORD"] = lPassword
                    // the variable goes through to WSL
                    if (onWindows) environment()["WSLENV"] = "DRISS_P12_PASSWORD"
                }
                .start()
            if (lProcess.waitFor() != 0) {
                throw GradleException("${lZip.name} could not be signed for macOS")
            }
        }
    }
}

val signServerPackages by tasks.registering {
    group = "distribution"
    description = "Signs the server packages (Ed25519, key from local.properties): writes <file>.sig."
    // the macOS zips first: the update signature covers the zip as it will be published
    dependsOn(signMacApps)
    doLast {
        val lLocal = Properties().apply {
            val lFile = rootProject.file("local.properties")
            if (lFile.isFile) lFile.inputStream().use { load(it) }
        }
        val lStore = lLocal.getProperty("drissUpdateKeystore")
            ?: throw GradleException("no drissUpdateKeystore in local.properties")
        val lPassword = lLocal.getProperty("drissUpdateKeystorePassword")?.toCharArray()
            ?: throw GradleException("no drissUpdateKeystorePassword in local.properties")
        val lKeyStore = KeyStore.getInstance("PKCS12")
        file(lStore).inputStream().use { lKeyStore.load(it, lPassword) }
        val lKey = lKeyStore.getKey("driss-update", lPassword) as PrivateKey
        val lPublic = lKeyStore.getCertificate("driss-update").publicKey

        val lDir = providers.gradleProperty("packagesDir").map { file(it) }
            .getOrElse(layout.buildDirectory.dir("installer").get().asFile)
        val lPackages = lDir.listFiles { lFile ->
            lFile.isFile && Regex("""DRISS-server-[\d.]+-.+\.(exe|zip|run)""").matches(lFile.name)
        }.orEmpty()
        if (lPackages.isEmpty()) {
            throw GradleException("no package to sign in $lDir")
        }
        for (lPackage in lPackages) {
            val lMessage = (lPackage.name + "\n").toByteArray(Charsets.UTF_8) + lPackage.readBytes()
            val lSigner = Signature.getInstance("Ed25519")
            lSigner.initSign(lKey)
            lSigner.update(lMessage)
            val lSignature = lSigner.sign()
            // checked at once with the public key, as the server will
            val lVerifier = Signature.getInstance("Ed25519")
            lVerifier.initVerify(lPublic)
            lVerifier.update(lMessage)
            check(lVerifier.verify(lSignature)) { "signature of ${lPackage.name} does not verify" }
            File(lDir, lPackage.name + ".sig")
                .writeText(Base64.getEncoder().encodeToString(lSignature) + "\n", Charsets.US_ASCII)
            println("signed ${lPackage.name}")
        }
    }
}
