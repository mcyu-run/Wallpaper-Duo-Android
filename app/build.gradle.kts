plugins {
    id("com.android.application")
}

android {
    namespace = "dev.thor.duo"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    defaultConfig {
        applicationId = "dev.thor.duo"
        minSdk = 30
        targetSdk = 35
        versionCode = 13
        versionName = "1.5.3"
    }
    androidResources {
        noCompress += listOf("pkg", "mp4")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}
