import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Release signing is optional and stays OUTSIDE the project (never commit it). Put storeFile,
 * storePassword, keyAlias and keyPassword in ~/.android-signing/clashtimers/keystore.properties,
 * or pass another file with -PclashtimersSigning=<path to keystore.properties>.
 * Without one, assembleRelease builds an unsigned APK. See "Building from source" in the README.
 */
val signingPropsFile: File = (findProperty("clashtimersSigning") as String?)?.let(::File)
    ?: File(System.getProperty("user.home"), ".android-signing/clashtimers/keystore.properties")
val signingProps: Properties? = signingPropsFile.takeIf { it.isFile }?.let { f ->
    Properties().apply { f.inputStream().use(::load) }
}

android {
    namespace = "com.killersparrow1.clashtrackers"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        // CI passes -PdevBuild=true for every build that is not on main. That build installs next to the real app
        // (package ...clashtrackers.dev, labelled "Clash Trackers Dev"), with its own data, widgets and permissions,
        // so a test build never touches the released app. Releases (main) keep the plain package name.
        val devBuild = findProperty("devBuild") == "true"
        applicationId = "com.killersparrow1.clashtrackers" + if (devBuild) ".dev" else ""
        manifestPlaceholders["appLabel"] = if (devBuild) "Clash Trackers Dev" else "@string/app_name"
        // The launcher shortcuts name their target package from this (res/xml/shortcuts.xml).
        resValue("string", "app_package", applicationId!!)
        minSdk = 26
        targetSdk = 37
        // GitHub Actions passes the next release number (-PappVersionName=2.4 -PappVersionCode=204, from the
        // newest CT tag), so dev and release builds count upward together. The values below are only used
        // for local builds. Releases are named CT<versionName> (CT2.4 ... CT2.9, CT3.0).
        versionCode = (findProperty("appVersionCode") as String?)?.toInt() ?: 4
        versionName = (findProperty("appVersionName") as String?) ?: "2.2"
        // Shown in crash reports (crash/CrashReporter.kt). R8 is off in every build (see release below).
        manifestPlaceholders["r8"] = "off"
        // True when the Clash Companion accessibility service is part of the build. The Play Protect safe build types turn it off.
        buildConfigField("boolean", "COMPANION", "true")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // One fixed key for every debug build (CI and local), so a new APK installs OVER the old one
        // without uninstalling. This key is public on purpose (not secret); real releases use "release".
        create("fixedDebug") {
            storeFile = rootProject.file("app/debug-signing.keystore")
            storePassword = "android"
            keyAlias = "clashtrackersdebug"
            keyPassword = "android"
        }
        if (signingProps != null) {
            create("release") {
                storeFile = File(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("fixedDebug")
        }
        release {
            // Without keystore.properties Gradle builds app-release-unsigned.apk, which phones refuse to install.
            // CI passes -PreleaseWithDebugKey=true when no real key is configured, so the release build is still signed with the
            // key existing installs were signed with (a new APK installs over the old one) but is NOT debuggable.
            signingConfig = signingConfigs.findByName("release")
                ?: if (findProperty("releaseWithDebugKey") == "true") signingConfigs.getByName("fixedDebug") else null
            // R8 is OFF on purpose: 1.0.1's R8 build crashed at start-up on Android 10
            // with IllegalAccessError (a merged Kotlin class could no longer reach a package-private
            // one). The app goes to many different phones, so no code shrinking or renaming.
            // Resource shrinking needs R8 code shrinking, so it is off too.
            optimization {
                enable = false
            }
        }
        // Play Protect safe builds: the same code, but the accessibility service is not declared (src/safe and src/safeDebug
        // remove it from the manifest), because Play Protect blocks sideloaded apps that declare one. "safe" is the release
        // twin (assembleSafe), "safeDebug" the debug twin (assembleSafeDebug). Same package and key as the normal build, so
        // either one installs over the other.
        create("safe") {
            initWith(getByName("release"))
            buildConfigField("boolean", "COMPANION", "false")
        }
        create("safeDebug") {
            initWith(getByName("debug"))
            buildConfigField("boolean", "COMPANION", "false")
        }
    }
    lint {
        // Lint runs in its own checks; a lint finding must not stop the release APK from being built.
        checkReleaseBuilds = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        // The dev build's package name is written into a string (resValue "app_package") for the shortcuts.
        resValues = true
        // BuildConfig.COMPANION (see defaultConfig).
        buildConfig = true
        // The Shizuku clipboard watcher's interface (src/main/aidl).
        aidl = true
    }
}

dependencies {
    // Optional auto-import through Shizuku: official API and provider, plus the hidden-API exemption the watcher needs.
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.hiddenapibypass)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
/**
 * `./gradlew archiveRelease` = assembleRelease, then copies app-release.apk to ClashTimers-<version>.apk
 * in the project root. R8 is off, so there is no mapping file: crash reports are readable as-is.
 */
abstract class ArchiveReleaseTask : DefaultTask() {
    @get:InputFile abstract val apk: RegularFileProperty
    @get:OutputFile abstract val apkOut: RegularFileProperty

    @TaskAction
    fun archive() {
        apk.get().asFile.copyTo(apkOut.get().asFile, overwrite = true)
        logger.lifecycle("APK -> ${apkOut.get().asFile}")
    }
}

val releaseVersion = android.defaultConfig.versionName!!
tasks.register<ArchiveReleaseTask>("archiveRelease") {
    dependsOn("assembleRelease")
    apk.set(layout.buildDirectory.file("outputs/apk/release/app-release.apk"))
    apkOut.set(rootProject.layout.projectDirectory.file("ClashTimers-$releaseVersion.apk"))
}
