// The core of the DRISS client: the client's logic, without Android -- the
// keyboard's output into the protocol, the server's keyboard, "follow the remote computer",
// my layouts. Code in commonMain only: what does not exist on iPhone is refused by the
// compiler from now on. No iOS target yet (it needs macOS).
plugins {
    id("org.jetbrains.kotlin.multiplatform")
}

kotlin {
    jvm {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8)
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":protocol"))
            api("com.github.boolgasoft.funcboard-android-keyboard-library:funcboard:0.2.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmTest.dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            // the layouts the tests check the logic against: those Funcboard publishes
            implementation("com.github.boolgasoft.funcboard-android-keyboard-library:funcboard-layouts:0.2.0")
        }
    }
}
