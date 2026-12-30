plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Releases get their version from the git tag, through -PappVersion.
val appVersion = providers.gradleProperty("appVersion").getOrElse("2.0.0-alpha0")

/** 2.1.3-beta2 -> 20103302: always grows, with alpha < beta < rc < final for a given version. */
fun versionCodeOf(version: String): Int {
    val match = Regex("""(\d{1,3})\.(\d{1,2})\.(\d{1,2})(?:-(alpha|beta|rc)(\d{1,2}))?""").matchEntire(version)
        ?: throw GradleException("Unsupported version '$version': expected 2.1.3 or 2.1.3-beta2")
    val (major, minor, patch, stage, number) = match.destructured
    val suffix = if (stage.isEmpty()) 999 else listOf("alpha", "beta", "rc").indexOf(stage) * 300 + number.toInt()
    return ((major.toInt() * 100 + minor.toInt()) * 100 + patch.toInt()) * 1000 + suffix
}

val signingKeystore = providers.environmentVariable("SIGNING_KEYSTORE").orNull

android {
    namespace = "fr.rgld.firenet"
    compileSdk = 36

    defaultConfig {
        // Same id as the Flutter app, so that a release signed with the same key can replace it.
        applicationId = "fr.Rgld_.firenet_unofficial"
        minSdk = 24
        targetSdk = 36
        versionCode = versionCodeOf(appVersion)
        versionName = appVersion
        buildConfigField("String", "FIRENET_URL", "\"https://www.rika-firenet.com\"")
    }

    signingConfigs {
        if (signingKeystore != null) {
            create("release") {
                storeFile = file(signingKeystore)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Without a key, the APK is built unsigned.
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
            // ./gradlew :app:installDebug -PfirenetUrl=http://10.0.2.2:8080 targets a local fake server.
            providers.gradleProperty("firenetUrl").orNull?.let {
                buildConfigField("String", "FIRENET_URL", "\"$it\"")
            }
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

    androidResources { generateLocaleConfig = true }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
}
