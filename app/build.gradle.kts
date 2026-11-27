import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Firebase is enabled when google-services.json is present.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

val localProps = Properties().apply {
    val propsFile = rootProject.file("local.properties")
    if (propsFile.exists()) {
        propsFile.inputStream().use { load(it) }
    }
}

fun propOrEnv(key: String, default: String = ""): String =
    localProps.getProperty(key, System.getenv(key) ?: default)

// Codemagic release signing configuration.
val ciKeystore = System.getenv("CM_KEYSTORE_PATH")
val ciStorePassword = System.getenv("CM_KEYSTORE_PASSWORD")
val ciKeyAlias = System.getenv("CM_KEY_ALIAS")
val ciKeyPassword = System.getenv("CM_KEY_PASSWORD")

val hasReleaseKey =
    !ciKeystore.isNullOrBlank() &&
    file(ciKeystore).exists() &&
    !ciStorePassword.isNullOrBlank() &&
    !ciKeyAlias.isNullOrBlank() &&
    !ciKeyPassword.isNullOrBlank()

// Prevent release APK/AAB packaging builds from silently using the debug signing key,
// while still allowing local unit tests and lint checks.
val releaseBuildRequested = gradle.startParameter.taskNames.any { task ->
    val lower = task.lowercase()
    lower.contains("release") && (lower.contains("assemble") || lower.contains("bundle") || lower.contains("package") || lower.contains("publish"))
}

if (releaseBuildRequested && !hasReleaseKey) {
    throw GradleException(
        """
        RELEASE SIGNING CONFIGURATION ERROR

        Codemagic did not provide a complete release keystore configuration.

        Check:
        1. The Android keystore reference is xstudio_keystore.
        2. The android_signing section is enabled in codemagic.yaml.
        3. Codemagic provides all CM_KEYSTORE variables.

        A debug-signed APK will not be produced as a release.
        """.trimIndent()
    )
}

android {
    namespace = "com.xstudio.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.xstudio.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"

        buildConfigField(
            "String",
            "SUPABASE_URL",
            "\"${propOrEnv("SUPABASE_URL")}\""
        )

        buildConfigField(
            "String",
            "SUPABASE_ANON_KEY",
            "\"${propOrEnv("SUPABASE_ANON_KEY")}\""
        )

        buildConfigField(
            "String",
            "XSTUDIO_API_BASE_URL",
            "\"${propOrEnv("XSTUDIO_API_BASE_URL")}\""
        )

        buildConfigField(
            "String",
            "DEFAULT_COBALT_URL",
            "\"https://xaynie-cobalt-api.onrender.com/\""
        )

        ndk {
            abiFilters += listOf(
                "arm64-v8a",
                "armeabi-v7a",
                "x86_64"
            )
        }
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(ciKeystore!!)
                storePassword = ciStorePassword
                keyAlias = ciKeyAlias
                keyPassword = ciKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }

        release {
            signingConfig = if (hasReleaseKey) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }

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
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.security.crypto)

    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.auth)
    implementation(libs.supabase.realtime)
    implementation(libs.supabase.storage)
    implementation(libs.supabase.functions)

    implementation(libs.ktor.client.okhttp)
    implementation(libs.okhttp)

    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")

    implementation(libs.haze)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.video)

    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.transformer)
    implementation(libs.androidx.media3.effect)
    implementation(libs.androidx.media3.muxer)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}