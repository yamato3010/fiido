import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val releaseVersion = Properties().apply {
    rootProject.file("release.properties").inputStream().use { load(it) }
}
val releaseVersionCode = releaseVersion.getProperty("versionCode").toInt()
val releaseVersionName = releaseVersion.getProperty("versionName")
require(releaseVersionCode in 1..2100000000) { "Invalid versionCode in release.properties" }
require(releaseVersionName.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+"))) {
    "versionName must use major.minor.patch format"
}
val releaseRepository = providers.gradleProperty("releaseRepository").orElse("yamato3010/fiido").get()
require(releaseRepository.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+"))) {
    "releaseRepository must use owner/repository format"
}
val releaseKeystore = providers.environmentVariable("FIIDO_KEYSTORE_PATH").orNull

android {
    namespace = "com.yamato3010.fiido"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.yamato3010.fiido"
        minSdk = 24
        targetSdk = 37
        versionCode = releaseVersionCode
        versionName = releaseVersionName
        buildConfigField("String", "RELEASE_REPOSITORY", "\"$releaseRepository\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("githubRelease") {
                storeFile = file(releaseKeystore)
                storePassword = providers.environmentVariable("FIIDO_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("FIIDO_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("FIIDO_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            signingConfig = signingConfigs.findByName("githubRelease")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.compose.material3)

    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.coil.compose)
    implementation(libs.jsoup)
    implementation(libs.okhttp)
    coreLibraryDesugaring(libs.desugar.jdk.libs.nio)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
