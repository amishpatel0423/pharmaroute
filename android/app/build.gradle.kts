import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.secrets)
}

// Release signing: CI passes KEYSTORE_FILE etc. as environment variables (decoded from GitHub secrets);
// locally you can use keystore.properties instead. See README, "Release signing".
val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun signingValue(env: String, prop: String): String? =
    System.getenv(env)?.takeIf { it.isNotBlank() } ?: keystoreProps.getProperty(prop)?.takeIf { it.isNotBlank() }

val releaseStoreFile = signingValue("KEYSTORE_FILE", "storeFile")

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun localProp(name: String): String? = localProps.getProperty(name)?.trim()?.takeIf { it.isNotBlank() }

/** The PharmaRoute project's OAuth Web client ID. Set once the Google Cloud project exists. */
val DEFAULT_WEB_CLIENT_ID = "973436964936-cnjknegmiufj0ljg8cdrupraqlc7i54h.apps.googleusercontent.com"

android {
    namespace = "com.pharmaroute"
    // Current Compose/AndroidX releases require compiling against API 37.1.
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.pharmaroute"
        minSdk = 26
        targetSdk = 36
        versionCode = 8
        versionName = "1.5.1"
        // Google sign-in: the OAuth *Web* client ID (not a secret; it identifies the app to Google).
        // Override with GOOGLE_WEB_CLIENT_ID in local.properties. Blank disables sign-in and Drive backup.
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${localProp("GOOGLE_WEB_CLIENT_ID") ?: DEFAULT_WEB_CLIENT_ID}\"")
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = signingValue("KEYSTORE_PASSWORD", "storePassword")
                keyAlias = signingValue("KEY_ALIAS", "keyAlias")
                keyPassword = signingValue("KEY_PASSWORD", "keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        // Test build for the Android Automotive emulator (a car whose own screen runs Android).
        // Adds the car-screen launcher activity; phone builds are unchanged. ./gradlew installAutomotive
        create("automotive") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".car"
            matchingFallbacks += "debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without a release keystore the release APK is signed with the debug key so it still installs.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

// Maps SDK key: MAPS_API_KEY in local.properties (never committed). CI writes it there from the
// MAPS_API_KEY GitHub secret. Without it the build still works and the map shows "Map unavailable".
secrets {
    propertiesFileName = "local.properties"
    defaultPropertiesFileName = "local.defaults.properties"
}

dependencies {
    implementation(project(":route"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.car.app)
    "automotiveImplementation"(libs.androidx.car.app.automotive)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.security.crypto)
    implementation(libs.play.services.location)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.reorderable)
    implementation(libs.maps.compose)
    implementation(libs.play.services.maps)
    implementation(libs.maps.utils)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.play.services.auth)

    testImplementation(libs.junit)
}
