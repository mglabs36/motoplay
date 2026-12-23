import java.util.Base64

import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.motoplay.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.motoplay.app"
        minSdk = 24
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "4.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
    }

    // İmza anahtarı depoda tutulmaz. GitHub'daki ANDROID_SIGNING secret'ı "şifre.base64(anahtar deposu)" biçimindedir.
    // Secret yoksa derleme geçici geliştirme anahtarıyla imzalanır; böyle bir APK yayımlanmaz (bkz. build.yml).
    val signing = System.getenv("ANDROID_SIGNING")?.filterNot { it.isWhitespace() }.orEmpty()
    signingConfigs {
        if (signing.isNotEmpty()) create("motoplay") {
            val pass = signing.substringBefore('.')
            storeFile = File.createTempFile("motoplay", ".p12").apply {
                deleteOnExit(); writeBytes(Base64.getDecoder().decode(signing.substringAfter('.')))
            }
            storeType = "pkcs12"
            storePassword = pass
            keyAlias = "motoplay"
            keyPassword = pass
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("motoplay") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=androidx.compose.ui.ExperimentalComposeUiApi",
        )
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { t ->
            t.systemProperty("robolectric.graphicsMode", "NATIVE")
            t.systemProperty("screenshot.dir", rootProject.file("screenshots").absolutePath)
            t.maxHeapSize = "3g"
        }
    }
}

// Yazı tipleri (SIL Open Font License) derleme sırasında Google Fonts deposundan indirilir.
val fontDir = file("src/main/assets/fonts")
val fontUrls = mapOf(
    "Rajdhani-Medium.ttf" to "https://raw.githubusercontent.com/google/fonts/main/ofl/rajdhani/Rajdhani-Medium.ttf",
    "Rajdhani-SemiBold.ttf" to "https://raw.githubusercontent.com/google/fonts/main/ofl/rajdhani/Rajdhani-SemiBold.ttf",
    "Rajdhani-Bold.ttf" to "https://raw.githubusercontent.com/google/fonts/main/ofl/rajdhani/Rajdhani-Bold.ttf",
    "Barlow-Regular.ttf" to "https://raw.githubusercontent.com/google/fonts/main/ofl/barlow/Barlow-Regular.ttf",
    "Barlow-Medium.ttf" to "https://raw.githubusercontent.com/google/fonts/main/ofl/barlow/Barlow-Medium.ttf",
    "Barlow-SemiBold.ttf" to "https://raw.githubusercontent.com/google/fonts/main/ofl/barlow/Barlow-SemiBold.ttf",
    "Barlow-Bold.ttf" to "https://raw.githubusercontent.com/google/fonts/main/ofl/barlow/Barlow-Bold.ttf",
    "Barlow-ExtraBold.ttf" to "https://raw.githubusercontent.com/google/fonts/main/ofl/barlow/Barlow-ExtraBold.ttf",
)
val downloadFonts by tasks.registering {
    outputs.dir(fontDir)
    doLast {
        fontDir.mkdirs()
        fontUrls.forEach { (name, url) ->
            val f = File(fontDir, name)
            if (!f.exists() || f.length() < 1000) {
                try {
                    URI(url).toURL().openStream().use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                } catch (e: Exception) {
                    f.delete()
                    logger.warn("Yazı tipi indirilemedi: $name (${e.message}) - sistem yazı tipi kullanılacak")
                }
            }
        }
    }
}
tasks.named("preBuild") { dependsOn(downloadFonts) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    implementation("org.osmdroid:osmdroid-mapsforge:6.1.20")
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    val camerax = "1.4.1"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-video:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("androidx.camera:camera-effects:$camerax")
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

tasks.withType<Test>().configureEach {
    testLogging {
        events("failed", "passed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = false
    }
}
