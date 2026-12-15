import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

val signingProps = Properties().apply {
    val file = System.getenv("MYANLEX_SIGNING_PROPS")?.let(::file)
        ?: rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use(::load)
}
fun signingValue(env: String, prop: String): String? =
    System.getenv(env)?.takeIf(String::isNotBlank)
        ?: signingProps.getProperty(prop)?.takeIf(String::isNotBlank)

val releaseStoreFile = signingValue("MYANLEX_STORE_FILE", "storeFile")?.let(::file)
val releaseStorePassword = signingValue("MYANLEX_STORE_PASSWORD", "storePassword")
val releaseKeyAlias = signingValue("MYANLEX_KEY_ALIAS", "keyAlias")
val releaseKeyPassword = signingValue("MYANLEX_KEY_PASSWORD", "keyPassword")
val hasReleaseSigning = releaseStoreFile?.isFile == true &&
    releaseStorePassword != null && releaseKeyAlias != null && releaseKeyPassword != null

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.mmeng.slangdictionary"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mmeng.slangdictionary"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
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

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    // Jetpack Compose Material 3
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Media3 ExoPlayer for bundled and downloaded MP3 playback
    val media3Version = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-common:$media3Version")

    // OkHttp for Free Dictionary API requests
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Room Local Database
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    // Kotlinx Serialization for JSON seed & API responses
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Zawgyi detection and Zawgyi-to-Unicode conversion (Google, Apache 2.0)
    implementation("com.google.myanmartools:myanmar-tools:1.2.0")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
}
