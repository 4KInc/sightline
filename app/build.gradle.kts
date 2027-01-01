import java.util.Properties

// Relay address, token and release signing come from local.properties (not committed):
//   sightline.relayUrl=http://10.0.2.2:8787        (release builds need the hosted https address)
//   sightline.relayToken=...
//   sightline.signing.storeFile=/path/to/release.keystore
//   sightline.signing.storePassword=...
//   sightline.signing.keyAlias=...
//   sightline.signing.keyPassword=...
// See docs/RELEASE.md.
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
/** The four release-signing settings from local.properties (values are never printed). */
val releaseSigning: Map<String, String?> = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
    .associateWith { localProps.getProperty("sightline.signing.$it") }

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.heartlinmachado.sightline"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.heartlinmachado.sightline"
        minSdk = 35
        targetSdk = 35
        versionCode = 2
        versionName = "1.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters.add("arm64-v8a") }
        buildConfigField("String", "RELAY_URL", "\"${localProps.getProperty("sightline.relayUrl", "http://10.0.2.2:8787")}\"")
        buildConfigField("String", "RELAY_TOKEN", "\"${localProps.getProperty("sightline.relayToken", "")}\"")
    }

    val signing = releaseSigning
    if (signing.values.all { !it.isNullOrBlank() }) {
        signingConfigs.create("release") {
            storeFile = file(signing.getValue("storeFile")!!)
            storePassword = signing.getValue("storePassword")
            keyAlias = signing.getValue("keyAlias")
            keyPassword = signing.getValue("keyPassword")
        }
    }

    buildTypes {
        debug {
            // The two-hand twist has never run on a headset, so it is on in debug builds only.
            buildConfigField("boolean", "TWO_HAND_TWIST", "true")
        }
        release {
            buildConfigField("boolean", "TWO_HAND_TWIST", "false")
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

/** Why a relay address can't go in a release build, or null if it's fine. */
fun releaseRelayProblem(url: String?): String? = when {
    url.isNullOrBlank() -> "sightline.relayUrl is not set in local.properties."
    "10.0.2.2" in url -> "sightline.relayUrl points at the emulator's host ($url)."
    Regex("""//(localhost|127\.|0\.0\.0\.0|\[::1])""").containsMatchIn(url) -> "sightline.relayUrl points at this computer ($url)."
    !url.startsWith("https://") -> "sightline.relayUrl must use https:// ($url)."
    else -> null
}

tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    doFirst {
        releaseRelayProblem(localProps.getProperty("sightline.relayUrl"))?.let {
            throw GradleException("Release build stopped: $it Set it to the hosted relay's https address. See docs/RELEASE.md.")
        }
        val missing = releaseSigning.filterValues { it.isNullOrBlank() }.keys
        if (missing.isNotEmpty()) {
            throw GradleException(
                "Release build stopped: local.properties is missing " +
                    missing.joinToString { "sightline.signing.$it" } + ", so the APK would be unsigned. See docs/RELEASE.md.",
            )
        }
        val store = file(releaseSigning.getValue("storeFile")!!)
        if (!store.isFile) throw GradleException("Release build stopped: sightline.signing.storeFile doesn't point at a file. See docs/RELEASE.md.")
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    implementation(platform(libs.spatial.bom))
    implementation(libs.spatial.core)
    implementation(libs.spatial.ui.platform)
    implementation(libs.spatial.ui.foundation)
    implementation(libs.spatial.ui.design)
    implementation(libs.spatial.ui.sense)
    implementation(libs.spatial.ui.tracking)
    implementation(libs.androidx.ui.tooling)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.appcompat)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    debugImplementation(libs.androidx.ui.tooling.preview)
}

configurations.all {
    resolutionStrategy {
        exclude("androidx.compose.ui", "ui")
        exclude("androidx.compose.ui", "ui-graphics")
        exclude("androidx.compose.ui", "ui-text")
        exclude("androidx.compose.foundation", "foundation")
    }
}
