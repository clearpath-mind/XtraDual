plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.navigation.safeargs)
    alias(libs.plugins.apollo)
}

kotlin {
    jvmToolchain(21)
}

// Kick OAuth config: -P property > environment > root .env (git-ignored).
// KICK_CLIENT_ID / KICK_OAUTH_BACKEND_HMAC_SECRET only have values for builds that
// opt into Kick login (see .env.example; maintainer-hosted backend by default).
// Never commit real secrets; the client_secret itself never ships in the APK,
// it lives only on the OAuth backend.
val kickDotEnv = rootProject.file(".env").takeIf { it.exists() }?.readLines()
    ?.mapNotNull { line ->
        val t = line.trim()
        val d = t.indexOf('=')
        if (d <= 0 || t.startsWith("#")) null else t.substring(0, d).trim() to t.substring(d + 1).trim().removeSurrounding("\"").removeSurrounding("'")
    }?.toMap() ?: emptyMap()
fun kickProp(name: String, default: String = ""): String =
    ((project.findProperty(name) as String?)?.trim()?.takeIf { it.isNotEmpty() })
        ?: System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }
        ?: kickDotEnv[name]?.takeIf { it.isNotEmpty() }
        ?: default
fun kickBuildConfig(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
val kickClientId = kickBuildConfig(kickProp("KICK_CLIENT_ID"))
val kickBackendUrl = kickBuildConfig(kickProp("KICK_OAUTH_BACKEND_BASE_URL", "https://kickauth.tiborlaszlo.ovh"))
val kickBackendHmac = kickBuildConfig(kickProp("KICK_OAUTH_BACKEND_HMAC_SECRET"))

android {
    signingConfigs {
        getByName("debug") {
            keyAlias = "debug"
            keyPassword = "123456"
            storeFile = file("debug-keystore.jks")
            storePassword = "123456"
        }
    }
    namespace = "com.github.andreyasadchy.xtra"
    compileSdk = 37

    defaultConfig {
        // XtraDual: own package, installs next to Xtra/XtraPlus without clashing
        applicationId = "com.github.clearpathmind.xtradual"
        minSdk = 24
        targetSdk = 37
        versionCode = 17
        versionName = "1.3.10-dual"
        buildConfigField("String", "KICK_CLIENT_ID", kickClientId)
        buildConfigField("String", "KICK_OAUTH_BACKEND_BASE_URL", kickBackendUrl)
        buildConfigField("String", "KICK_OAUTH_BACKEND_HMAC_SECRET", kickBackendHmac)
        val releaseNotesFile = rootProject.file("docs/release-notes.md")
        val escapedReleaseNotes = (if (releaseNotesFile.isFile) releaseNotesFile.readText(Charsets.UTF_8) else "")
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\r", "")
            .replace("\n", "\\n")
        buildConfigField("String", "RELEASE_NOTES", "\"$escapedReleaseNotes\"")
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-DEBUG"
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isShrinkResources = true
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    buildFeatures {
        buildConfig = true
        compose = true
        viewBinding = true
    }
    androidResources {
        generateLocaleConfig = true
    }
    lint {
        disable += "ContentDescription"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    packaging.jniLibs.excludes.addAll(listOf(
        "lib/x86/libtranslate_jni.so",
        "lib/x86/liblanguage_id_l2c_jni.so",
        "lib/x86_64/libtranslate_jni.so",
        "lib/x86_64/liblanguage_id_l2c_jni.so",
        "lib/armeabi-v7a/libtranslate_jni.so",
        "lib/armeabi-v7a/liblanguage_id_l2c_jni.so",
    ))
}

dependencies {
    compileOnly("com.google.j2objc:j2objc-annotations:3.0.0") // OkHttpDataSource SettableFuture
    implementation("com.google.mlkit:language-id:17.0.6")
    implementation("com.google.mlkit:translate:17.0.3")

    implementation(libs.material)
    implementation(libs.markwon.core)
    implementation(libs.markwon.linkify)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.activity.compose)
    implementation(libs.tv.material)

    implementation(libs.activity)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.coordinatorlayout)
    implementation(libs.core)
    implementation(libs.fragment)
    implementation(libs.lifecycle.service)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.navigation.fragment)
    implementation(libs.navigation.ui)
    implementation(libs.paging.runtime)
    implementation(libs.preference.ktx)
    implementation(libs.profileinstaller)
    implementation(libs.recyclerview)
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.room.paging)
    implementation(libs.swiperefreshlayout)
    implementation(libs.viewpager2)
    implementation(libs.webkit)
    implementation(libs.work.runtime)

    implementation(libs.cronet.api)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.conscrypt)
    implementation(libs.serialization.json)
    implementation(libs.apollo.api)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.ui)
    implementation(libs.media3.session)

    // Google Cast sender (mobile UI only, see cast/CastManager)
    implementation(libs.play.services.cast.framework)
    implementation(libs.mediarouter)

    implementation(libs.coil)
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.coil.okhttp)

    implementation(libs.glide)
    ksp(libs.glide.ksp)
    implementation(libs.glide.okhttp)
    implementation(libs.glide.webpdecoder)

    implementation(libs.coroutines)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20261213") // real org.json for JVM tests (android.jar stub throws)
}

apollo {
    @Suppress("ApolloEndpointNotConfigured")
    service("service") {
        packageName.set("com.github.andreyasadchy.xtra.graphql")
    }
}

// Delete large build log files from ~/.gradle/daemon/X.X/daemon-XXX.out.log
// Source: https://discuss.gradle.org/t/gradle-daemon-produces-a-lot-of-logs/9905
File("${project.gradle.gradleUserHomeDir.absolutePath}/daemon/${project.gradle.gradleVersion}").listFiles()?.forEach {
    if (it.name.endsWith(".out.log")) {
        // println("Deleting gradle log file: $it") // Optional debug output
        it.delete()
    }
}