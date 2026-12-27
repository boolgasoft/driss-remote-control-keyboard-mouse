import java.net.URI
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    // the list of the libraries the app ships, with their licenses: Settings > About
    id("com.mikepenz.aboutlibraries.plugin.android")
}

// The version, the server's too: gradle.properties (driss.release, driss.build,
// driss.protocolMin, driss.protocolMax); see CONTRIBUTING.md, "Changing the version".
val drissRelease = providers.gradleProperty("driss.release").get().toInt()
val drissBuild = providers.gradleProperty("driss.build").get().toInt()
val drissProtocolMin = providers.gradleProperty("driss.protocolMin").get().toInt()
val drissProtocolMax = providers.gradleProperty("driss.protocolMax").get().toInt()

// The APK is named after the application id: boolgasoft.driss-debug.apk
base {
    archivesName.set("boolgasoft.driss")
}

// Release signing: the key and its passwords come from local.properties, at the root of the
// repository, on the computer of the person who publishes (drissKeystore,
// drissKeystorePassword, drissKeyAlias, drissKeyPassword): a file git ignores, read by this
// build only. Without them the release is built unsigned: contributors and continuous
// integration build everything all the same.
val localProperties = Properties().apply {
    val lFile = rootProject.file("local.properties")
    if (lFile.isFile) {
        lFile.inputStream().use { load(it) }
    }
}
val releaseKeystore: String? = localProperties.getProperty("drissKeystore")

android {
    namespace = "boolgasoft.driss"
    compileSdk = 37

    defaultConfig {
        applicationId = "boolgasoft.driss"
        minSdk = 23
        targetSdk = 37
        // versionCode must grow at each install over a previous one: derived, not a
        // fifth number to manage.
        versionCode = drissRelease * 1000 + drissBuild
        versionName = "$drissRelease.$drissBuild.$drissProtocolMin.$drissProtocolMax"
        buildConfigField("int", "DRISS_RELEASE", "$drissRelease")
        buildConfigField("int", "DRISS_BUILD", "$drissBuild")
        buildConfigField("int", "DRISS_PROTOCOL_MIN", "$drissProtocolMin")
        buildConfigField("int", "DRISS_PROTOCOL_MAX", "$drissProtocolMax")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storeType = if (releaseKeystore.endsWith(".p12")) "PKCS12" else "JKS"
                storePassword = localProperties.getProperty("drissKeystorePassword")
                keyAlias = localProperties.getProperty("drissKeyAlias")
                keyPassword = localProperties.getProperty("drissKeyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            // R8: the code shrunk and optimised, the unused resources removed
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // no list of the dependencies added to the signing block: encrypted for Google alone, nobody
    // else can read what it says. The licenses screen lists them for everyone.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":driss-core"))
    implementation("com.github.boolgasoft.funcboard-android-keyboard-library:funcboard-compose:0.4.0")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("com.google.android.material:material:1.14.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.2")
    // the layouts are read off the UI thread
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    // Compose: the settings screen, then the keyboard
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.material3:material3")
    // arrows and cross of "My layouts"
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("com.mikepenz:aboutlibraries-compose-m3:15.3.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}

/**
 * The certificate authorities the app accepts besides those of an old Android (ReleaseTls):
 * Mozilla's list, as curl publishes it, checked against the SHA-256 published next to it. The
 * file is committed: a build never downloads it. To run before each release.
 */
tasks.register("updateCaCertificates") {
    group = "all projects"
    description = "Downloads Mozilla's list of certificate authorities into res/raw/cacert.pem."
    val lFile = layout.projectDirectory.file("src/main/res/raw/cacert.pem").asFile
    doLast {
        fun download(aUrl: String): ByteArray = URI(aUrl).toURL().openStream().use { it.readBytes() }
        val lList = download("https://curl.se/ca/cacert.pem")
        val lExpected = download("https://curl.se/ca/cacert.pem.sha256").decodeToString().trim().substringBefore(' ')
        val lSeen = MessageDigest.getInstance("SHA-256").digest(lList).joinToString("") { "%02x".format(it) }
        if (lSeen != lExpected) {
            throw GradleException("cacert.pem: SHA-256 $lSeen, $lExpected expected; nothing changed")
        }
        // the parser must read them all: a file cut or empty never replaces the one in place
        val lCount = CertificateFactory.getInstance("X.509")
            .generateCertificates(lList.inputStream()).size
        if (lCount < 50) {
            throw GradleException("cacert.pem: $lCount certificates only; nothing changed")
        }
        lFile.writeBytes(lList)
        println("$lCount certificate authorities, " +
            lList.decodeToString().lineSequence().first { "as of:" in it }.removePrefix("## "))
    }
}

/** The repository's NOTICE, copied into the app's assets: Settings > About > Open source licenses. */
abstract class NoticeAsset : DefaultTask() {
    @get:InputFile
    abstract val notice: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        notice.get().asFile.copyTo(outputDir.get().asFile.resolve("NOTICE"), overwrite = true)
    }
}

val noticeAsset = tasks.register<NoticeAsset>("noticeAsset") {
    notice.set(rootProject.layout.projectDirectory.file("NOTICE"))
}

androidComponents {
    onVariants { lVariant ->
        lVariant.sources.assets?.addGeneratedSourceDirectory(noticeAsset, NoticeAsset::outputDir)
    }
}
