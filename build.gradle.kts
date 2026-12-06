// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    id("com.android.application") version "9.2.1" apply false
    id("org.jetbrains.kotlin.multiplatform") version "2.4.21" apply false
    id("org.jetbrains.kotlin.jvm") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("com.mikepenz.aboutlibraries.plugin.android") version "15.3.0" apply false
}


// Two tasks for the whole repository, in the Gradle window under DRISS > Tasks > all projects.
//  - buildAll: compiles everything, runs the JVM and unit tests and lint (what ▶ skips);
//  - packageAllDebug: gathers in build/dist/ what is installed on a machine: server/
//    (driss.jar, lib/) and client/ (the debug APK, its version in its name);
//  - packageAllRelease: build/dist-release/, what a GitHub release offers: driss-<version>.apk
//    (signed when local.properties gives the key, see the app's build) and
//    driss-server-<version>.zip (driss.jar, lib/, LICENSE, NOTICE, THIRD-PARTY.txt), and
//    versions.json (the protocols of the release, read by the app before offering itself).

// The APK name below reads the version the application declares.
evaluationDependsOn(":app")

fun versionName(path: String): String =
    project(path).extensions.getByType<com.android.build.api.dsl.ApplicationExtension>()
        .defaultConfig.versionName ?: "unknown"

val buildAll by tasks.registering {
    group = "all projects"
    description = "Compiles every module, runs the tests and lint."
    dependsOn(
        ":protocol:jvmTest", ":driss-core:jvmTest",
        ":server:build",
        ":app:assembleDebug", ":app:testDebugUnitTest", ":app:lintDebug",
    )
}

val packageAllDebug by tasks.registering(Sync::class) {
    group = "all projects"
    description = "Puts the server (driss.jar, lib/) and the debug APK in build/dist/server and build/dist/client."
    into(layout.buildDirectory.dir("dist"))
    into("server") {
        from(project(":server").tasks.named("dist"))
    }
    for ((lPath, lName) in listOf(":app" to "driss")) {
        val lVersion = versionName(lPath)
        dependsOn("$lPath:assembleDebug")
        into("client") {
            from(project(lPath).layout.buildDirectory.dir("outputs/apk/debug")) {
                include("*.apk")
                rename { "$lName-$lVersion-debug.apk" }
            }
        }
    }
}

// The public version: release.build ("2.0"), the protocol numbers left to the log and "About".
val publicVersion = versionName(":app").split(".").take(2).joinToString(".")

val serverZip by tasks.registering(Zip::class) {
    archiveFileName.set("driss-server-$publicVersion.zip")
    destinationDirectory.set(layout.buildDirectory.dir("tmp/server-zip"))
    into("driss-server-$publicVersion") {
        from(project(":server").tasks.named("dist"))
        from("LICENSE", "NOTICE")
        from(project(":server").tasks.named("thirdPartyNotice"))
    }
}

/**
 * versions.json: the release's version and protocols, for the app of an earlier release, which
 * offers this one only if it can still talk to every server it knows (ReleaseVersions in the
 * protocol module reads it: same format).
 */
val releaseVersions by tasks.registering {
    val lValues = listOf("release", "build", "protocolMin", "protocolMax")
        .associateWith { providers.gradleProperty("driss.$it").get().toInt() }
    val lFile = layout.buildDirectory.file("release-versions/versions.json")
    inputs.property("values", lValues)
    outputs.file(lFile)
    doLast {
        lFile.get().asFile.writeText(
            "{\"version\": \"${lValues["release"]}.${lValues["build"]}\", " +
                "\"protocolMin\": ${lValues["protocolMin"]}, \"protocolMax\": ${lValues["protocolMax"]}}\n")
    }
}

val packageAllRelease by tasks.registering(Sync::class) {
    group = "all projects"
    description = "Puts the release APK (signed if the key is set), the server's zip and versions.json in build/dist-release."
    // the app's build signs when local.properties names the key
    val lSigned = file("local.properties").let { lFile ->
        lFile.isFile && lFile.readLines().any { it.trim().startsWith("drissKeystore=") }
    }
    dependsOn(":app:assembleRelease")
    into(layout.buildDirectory.dir("dist-release"))
    from(serverZip)
    from(releaseVersions)
    from(project(":app").layout.buildDirectory.dir("outputs/apk/release")) {
        include(if (lSigned) "*-release.apk" else "*-release-unsigned.apk")
        rename { if (lSigned) "driss-$publicVersion.apk" else "driss-$publicVersion-unsigned.apk" }
    }
}
