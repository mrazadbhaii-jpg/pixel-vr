plugins { id("com.android.application") }
android {
    namespace = "com.pixelnest.pixelvr"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.pixelnest.pixelvr"
        minSdk = 29
        targetSdk = 34
        versionCode = 10
        versionName = "10.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    signingConfigs {
        create("fixed") {
            storeFile = file(System.getenv("VR_KEYSTORE_PATH") ?: "vr-release.p12")
            storePassword = System.getenv("VR_KEYSTORE_PASSWORD")
            keyAlias = "mono"
            keyPassword = System.getenv("VR_KEY_PASSWORD")
            storeType = "PKCS12"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("fixed") }
        release { isMinifyEnabled = true; isShrinkResources = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")); signingConfig = signingConfigs.getByName("fixed") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

dependencies { implementation("com.google.mediapipe:tasks-vision:0.10.14") }
