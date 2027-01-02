plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.vault.app"
    compileSdk = 35
    defaultConfig { applicationId = "com.vault.app"; minSdk = 28; targetSdk = 35; versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 0); versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0"); testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
    signingConfigs {
        create("upload") {
            System.getenv("KEYSTORE_FILE")?.let { storeFile = file(it) }
            storePassword = System.getenv("SIGNING_PASSWORD")
            keyAlias = "keyora"
            keyPassword = System.getenv("SIGNING_PASSWORD")
        }
    }
    testBuildType = "qa"
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        create("qa") { initWith(getByName("debug")); applicationIdSuffix = ".qa" }
        release {
            isMinifyEnabled = true; isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (System.getenv("KEYSTORE_FILE") != null) "upload" else "debug")
        }
    }
    packaging { resources { excludes += "META-INF/versions/**" } }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
}
