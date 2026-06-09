plugins {
    alias(libs.plugins.agp.app)
    alias(libs.plugins.kotlin)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.injector"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.injector"
        minSdk = 29
        targetSdk = 35
        versionCode = 42
        versionName = "1.12.0"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildTypes {
        release {
            // R8 full-mode tree-shake: removes unused Compose/Material3/libsu
            // classes (~30 MB savings). Resource shrinking strips unused
            // drawables/strings/layouts pulled in transitively.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Use debug signing config so `assembleRelease` works without
            // a release keystore. User can override for actual production.
            signingConfig = signingConfigs.getByName("debug")
        }
        // Debug intentionally left unminified — minification on debug builds
        // BLOATS the APK (~55→90 MB) because debug retains source-map +
        // line-number metadata. Use `assembleRelease` for the install APK.
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(project(":common"))

    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.activity.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.libsu.core)

    debugImplementation(libs.compose.ui.tooling)
}
