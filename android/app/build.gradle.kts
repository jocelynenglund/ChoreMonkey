import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing: from env vars, or from the gitignored android/keystore.properties (same names).
// Without them a release build is left unsigned. It is never signed with a debug key.
val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun signingValue(key: String): String? =
    (keystoreProps.getProperty(key) ?: System.getenv(key))?.takeIf { it.isNotBlank() }

val keystorePath = signingValue("UPLOAD_KEYSTORE_PATH")

val liveSite = "https://choremonkey.itsybit.se"
val liveApi = "https://itsybitsylist-api.azurewebsites.net"

android {
    namespace = "se.itsybit.choremonkey.home"
    compileSdk = 37

    defaultConfig {
        applicationId = "se.itsybit.choremonkey.home"
        minSdk = 26
        targetSdk = 37
        versionCode = (findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("versionName") as String?) ?: "1.0"
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = signingValue("UPLOAD_KEYSTORE_PASSWORD")
                keyAlias = signingValue("UPLOAD_KEY_ALIAS")
                keyPassword = signingValue("UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // Only the debug build can be pointed somewhere else: -PsiteUrl=... -PapiUrl=...
            buildConfigField("String", "SITE_URL", "\"${findProperty("siteUrl") ?: liveSite}\"")
            buildConfigField("String", "API_URL", "\"${findProperty("apiUrl") ?: liveApi}\"")
        }
        release {
            isMinifyEnabled = false
            buildConfigField("String", "SITE_URL", "\"$liveSite\"")
            buildConfigField("String", "API_URL", "\"$liveApi\"")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true // Glance widgets are written with the Compose compiler.
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.webkit)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
