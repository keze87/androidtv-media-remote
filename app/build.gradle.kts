import java.io.File
import java.util.Calendar
import java.util.Properties
import java.util.TimeZone

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.kotlinx.kover")
    id("dev.detekt")
    id("org.jlleitschuh.gradle.ktlint")
}

val keystorePropsFile: File? = rootProject.file("keystore.properties").takeIf { it.isFile }

val keystoreProps =
    Properties().apply {
        keystorePropsFile?.inputStream()?.use { load(it) }
    }

val rawKeystorePath: String? =
    keystoreProps.getProperty("storeFile")?.trim()?.takeIf { it.isNotEmpty() }
        ?: System.getenv("CARPINCHO_KEYSTORE_PATH")?.trim()?.takeIf { it.isNotEmpty() }
        ?: System.getenv("ROCKOLA_KEYSTORE_PATH")?.trim()?.takeIf { it.isNotEmpty() }

val releaseKeystoreFile: File? =
    rawKeystorePath
        ?.let { path ->
            val f = File(path)
            if (f.isAbsolute) f else (keystorePropsFile?.parentFile ?: rootProject.projectDir).resolve(f)
        }?.takeIf { it.isFile }

val releaseStorePassword: String? =
    keystoreProps.getProperty("storePassword")?.takeIf { it.isNotEmpty() }
        ?: System.getenv("CARPINCHO_KEYSTORE_PASSWORD")
        ?: System.getenv("ROCKOLA_KEYSTORE_PASSWORD")
        ?: System.getenv("ROCKOLA_KEYSTORE_PASS")

val releaseKeyAlias: String? =
    keystoreProps.getProperty("keyAlias")?.takeIf { it.isNotEmpty() }
        ?: System.getenv("CARPINCHO_KEY_ALIAS")
        ?: System.getenv("ROCKOLA_KEY_ALIAS")

val releaseKeyPassword: String? =
    keystoreProps.getProperty("keyPassword")?.takeIf { it.isNotEmpty() }
        ?: System.getenv("CARPINCHO_KEY_PASSWORD")
        ?: System.getenv("ROCKOLA_KEY_PASSWORD")
        ?: System.getenv("ROCKOLA_KEY_PASS")
        ?: releaseStorePassword

android {
    namespace = "ar.carpincho.plaympv"
    compileSdk = 36

    defaultConfig {
        val buildUtcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val computedVersionCode =
            (buildUtcCal.get(Calendar.YEAR) - 2020) * 1000000 +
                buildUtcCal.get(Calendar.DAY_OF_YEAR) * 1440 +
                buildUtcCal.get(Calendar.HOUR_OF_DAY) * 60 +
                buildUtcCal.get(Calendar.MINUTE)
        val computedVersionName =
            String.format(
                "%02d.%02d.%02d-%02d%02d",
                buildUtcCal.get(Calendar.YEAR) % 100,
                buildUtcCal.get(Calendar.MONTH) + 1,
                buildUtcCal.get(Calendar.DAY_OF_MONTH),
                buildUtcCal.get(Calendar.HOUR_OF_DAY),
                buildUtcCal.get(Calendar.MINUTE),
            )
        val baseVersionCode =
            (
                project.findProperty("ANDROID_VERSION_CODE")?.toString()?.trim()
                    ?: System.getenv("ANDROID_VERSION_CODE")?.trim()
            )?.takeIf { it.isNotEmpty() }
                ?.toInt()
                ?: computedVersionCode
        val baseVersionName =
            (
                project.findProperty("ANDROID_VERSION_NAME")?.toString()?.trim()
                    ?: System.getenv("ANDROID_VERSION_NAME")?.trim()
            )?.takeIf { it.isNotEmpty() }
                ?: computedVersionName

        applicationId = "ar.carpincho.plaympv"
        minSdk = 24
        targetSdk = 35
        versionCode = baseVersionCode
        versionName = baseVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            // Incluimos armeabi-v7a (TV 32-bit) y arm64-v8a evitando .so de x86
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
        }
    }

    signingConfigs {
        if (releaseKeystoreFile != null &&
            !releaseStorePassword.isNullOrEmpty() &&
            !releaseKeyAlias.isNullOrEmpty() &&
            !releaseKeyPassword.isNullOrEmpty()
        ) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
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

    testOptions {
        unitTests.isReturnDefaultValues = true
        managedDevices {
            localDevices {
                create("pixelPhoneApi34") {
                    device = "Pixel 6"
                    apiLevel = 34
                    systemImageSource = "aosp-atd"
                }
                create("androidTvApi34") {
                    device = "Television (1080p)"
                    apiLevel = 34
                    systemImageSource = "android-tv"
                }
            }
        }
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        allWarningsAsErrors.set(
            providers.gradleProperty("warningsAsErrors").map { it.toBoolean() }.orElse(false),
        )
    }
}

detekt {
    buildUponDefaultConfig = true
    allRules = false
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    baseline = file("detekt-baseline.xml")
    ignoreFailures = false
}

ktlint {
    android.set(true)
    ignoreFailures.set(false)
    reporters {
        reporter(org.jlleitschuh.gradle.ktlint.reporter.ReporterType.PLAIN)
        reporter(org.jlleitschuh.gradle.ktlint.reporter.ReporterType.HTML)
    }
}

kover {
    reports {
        verify {
            rule("Piso mínimo de cobertura de líneas") {
                minBound(23)
            }
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.tv:tv-material:1.0.0")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.datastore:datastore-preferences:1.1.4")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("io.github.abdallahmehiz:mpv-android-lib:0.2.2")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.5.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")

    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.10.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
