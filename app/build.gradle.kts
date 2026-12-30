plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Keep the installed application ID for upgrades from the Studio build.
val privateStore = providers.environmentVariable("LEICA_ISH_DEBUG_STORE").orNull
android {
    namespace = "id.fajri.leicaglass"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    defaultConfig {
        applicationId = "id.fajri.leicaglass.studio"
        minSdk = 30
        targetSdk = 35
        versionCode = 6
        versionName = "0.6.0"
    }
    signingConfigs.getByName("debug") {
        if (!privateStore.isNullOrBlank()) storeFile = file(privateStore)
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"),"proguard-rules.pro")
            // Local, explicitly requested optimized QA build only. Production needs its own key.
            if (providers.gradleProperty("signForQa").orNull == "true") signingConfig = signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.heifwriter:heifwriter:1.1.0")
    testImplementation("junit:junit:4.13.2")
}
