plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "fr.rgld.firenet"
    compileSdk = 36

    defaultConfig {
        // Same id as the Flutter app, so that a release signed with the same key can replace it.
        applicationId = "fr.Rgld_.firenet_unofficial"
        minSdk = 24
        targetSdk = 36
        versionCode = 4
        versionName = "2.0.0-alpha01"
        buildConfigField("String", "FIRENET_URL", "\"https://www.rika-firenet.com\"")
    }

    buildTypes {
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
