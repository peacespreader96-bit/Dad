import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val localKeystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

fun signProp(envKey: String, propKey: String): String? =
    System.getenv(envKey)?.takeIf { it.isNotBlank() }
        ?: localKeystoreProps.getProperty(propKey)?.takeIf { it.isNotBlank() }

val ksPath = signProp("KEYSTORE_FILE", "storeFile")
val ksPass = signProp("KEYSTORE_PASSWORD", "storePassword")
val kAlias = signProp("KEY_ALIAS", "keyAlias")
val kPass = signProp("KEY_PASSWORD", "keyPassword")
val hasReleaseSigning = ksPath != null && ksPass != null && kAlias != null && kPass != null && file(ksPath).exists()

val appVersionName = (project.findProperty("versionName") as String?)?.removePrefix("v") ?: "1.0.0"
val appVersionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1

android {
    namespace = "com.peacespreader.amjad"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.peacespreader.amjad"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(ksPath!!)
                storePassword = ksPass
                keyAlias = kAlias
                keyPassword = kPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            applicationIdSuffix = ""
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
        buildConfig = true
    }
}

dependencies {
    // Ultra-minimal: ONLY AndroidX Core KTX (for FileProvider & modern Edge-to-Edge)
    implementation("androidx.core:core-ktx:1.15.0")
}
