import java.time.Duration
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}

android {
    namespace = "xyz.prognoslabs.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "xyz.prognoslabs.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 91
        // v1.1.63: design v2 premium dark lime.
        // v1.1.58: sports v2 list rows (team left, one multiplier button right, no cents, no payout line) and the sports basket: many picks, one per event, max 10, separate trades at 3 USDT or more each, no combined odds.
        // v1.1.52: voice speed. Adaptive endpointing on the
        // speech span (400 ms short answers, 450/700/1000 ms by
        // turn length), speculative transcription on long turns,
        // parse-first retry (the second cloud call runs only
        // when the first parse is weak), a Processing sheet the
        // moment speech ends with a 5 s still-working note and a
        // 14 s ask-again watchdog, tap-to-send, prefetch and
        // connection warm-up at mic tap, freshness labels past
        // 15 s, big-number balance and price cards, faster fill
        // polling, and coarse per-turn timing buckets. The
        // spoken yes and the biometric gate are unchanged.
        // v1.1.51: Prognos Points and the Daily PnL board (variant
        // A, minimal and quiet). The home screen gains a Points
        // row and the Daily PnL winners and losers tables; the
        // profile gains the points card, the traded stats and
        // recent points. Points land on filled trades only, 1
        // point for every $10 traded, part amounts carry over.
        // v1.1.49: the UI audit fix build. Money truth: no fake
        // performance figures, real holdings and history, loading
        // states instead of dashes and false empty states, state
        // specific trade buttons, Buy Down naming, one share
        // estimator and percent prices everywhere, locale pinned
        // money formatting. System: 48dp tap targets, AA contrast
        // tokens, font scale safe heights, keyboard insets, pull
        // to refresh, voice waveform from the real mic level.
        // v1.1.48: voice side logic fixed (last side word wins,
        // negation flips, a sell verb with an Up side asks instead
        // of trading), spoken yes and no parsed in the order
        // language, gentler capture trim so leading words survive,
        // price and chart questions routed right, cloud timeout
        // and watchdog aligned with on-device fallback on the same
        // audio. Money path: an order reply with no order id is a
        // failure, fills are confirmed before success wording, one
        // client order id per confirmed intent, amount, minimum
        // and balance checked before the biometric prompt.
        // Release hardening: Gson keep rules for the data package
        // and certificate pinning for prognoslabs.xyz. Provider
        // and library names removed from shipped identifiers.
        // Voice enrollment and the voiceprint check machinery are
        // removed; the biometric prompt stays the identity gate.
        versionName = "1.1.81"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // The speech library's native code: 64-bit and 32-bit ARM.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
        externalNativeBuild {
            cmake {
                version = "3.22.1"
                cppFlags += "-O2"
                arguments += "-DANDROID_STL=c++_shared"
            }
        }
    }

    // The native library build, under app/src/main/cpp.
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // v1.1.18: one stable signing key for every cloud build, restored
    // from repo secrets by the workflow. Without the properties file
    // (a local checkout) debug keeps Gradle's default debug key and
    // nothing breaks. This is what makes each new APK install over
    // the last one on the phone instead of failing with a signature
    // mismatch, which is what happened between v1.1.17 and fix1.
    signingConfigs {
        if (rootProject.file("signing.properties").exists()) {
            create("prognos") {
                val props = Properties()
                rootProject.file("signing.properties").inputStream().use { props.load(it) }
                storeFile = file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            signingConfigs.findByName("prognos")?.let { signingConfig = it }
        }
        release {
            signingConfigs.findByName("prognos")?.let { signingConfig = it }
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

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        // v9: Settings > About shows the version from BuildConfig.
        buildConfig = true
    }

    // v1.1.6: Robolectric needs the merged manifest and resources
    // passed to the unit-test JVM, or it cannot resolve MainActivity
    // and every UI test fails before it starts.
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.5")
    implementation("androidx.activity:activity-compose:1.9.2")
    // v1.1.25: the release build runs lintVital, and it refuses the
    // mic permission launcher (registerForActivityResult in
    // MainActivity) while Fragment resolves to 1.2.5: the activity
    // result APIs need Fragment 1.3.0 or newer. Nothing in the graph
    // pulls a newer Fragment, so pin it explicitly. FragmentActivity
    // is only the host here (the UI is all Compose), so the bump is
    // the host the activity library is built against.
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3:1.3.0")
    // v1.1.9: tried material-icons-core for APK size; nearly every
    // icon the app uses (Mic, History, ShowChart, PieChart,
    // AccountBalanceWallet, Visibility, StarOutline, DarkMode,
    // LightMode, SwapHoriz) is extended-only, so the extended
    // library stays. The dex is dominated by it, but there is no
    // easy win here without redrawing the icons.
    implementation("androidx.compose.material:material-icons-extended:1.7.0")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    // v1.1.54: periodic BTC and ETH price alert checks.
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Encrypted storage for the auth token and the trading session.
    // If it cannot be created on a device, TokenStore and VoiceStore
    // keep the values in memory only and never write them to disk in
    // plain text. (The logging interceptor was removed in v1.1.8: it
    // was never wired in, and if it ever were it would log the
    // Authorization and session headers.)
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.biometric:biometric:1.1.0")
    // v1.1.10: Firebase Analytics (Google Analytics). The BOM pins
    // consistent library versions; only firebase-analytics is used.
    // No other Firebase product is wired in.
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-analytics")

    testImplementation("junit:junit:4.13.2")
    testImplementation("com.google.code.gson:gson:2.11.0")
    // v1.1.13: a local HTTP server for the model download tests.
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    // v1.1.6: Robolectric + Compose UI tests, because the box has no
    // KVM and no emulator can boot on it. The voice screens render
    // and behave on the JVM instead: the mic button, the listening
    // sheet, the confirm card, the enrollment and history screens,
    // in light and dark.
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// The build box reaches the internet through a local proxy. The test
// JVM does not inherit it from the shell, so Robolectric's download
// of its android-all framework jar fails with a socket error without
// it. Read the proxy from the environment when present; when there is
// no proxy set, nothing changes.
tasks.withType<Test>().configureEach {
    System.getenv("https_proxy")?.let { proxy ->
        val hostPort = proxy.substringAfter("://", proxy).substringBefore("/")
        val host = hostPort.substringBefore(":")
        val port = hostPort.substringAfter(":", "").toIntOrNull()
        if (host.isNotEmpty() && port != null) {
            systemProperty("https.proxyHost", host)
            systemProperty("https.proxyPort", port.toString())
            systemProperty("http.proxyHost", host)
            systemProperty("http.proxyPort", port.toString())
            systemProperty("http.nonProxyHosts", "localhost|127.0.0.1")
            systemProperty("https.nonProxyHosts", "localhost|127.0.0.1")
        }
    }
}

// CI354/355: a hung unit test must fail fast with a name in the
// log, not burn the whole 30 minute job. Normal test step is
// well under this on CI. CI357: Duration is imported at the top.
// The fully qualified java.time.Duration does not resolve here,
// because the java extension accessor shadows the java package
// in this Kotlin DSL script.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    timeout.set(Duration.ofMinutes(12))
}
