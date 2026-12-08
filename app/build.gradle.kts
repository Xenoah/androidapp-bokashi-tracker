plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "jp.local.bokashi"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "jp.local.bokashi"
        providers.gradleProperty("targetAbi").orNull?.let { abi ->
            require(abi in setOf("arm64-v8a","armeabi-v7a","x86","x86_64"))
            ndk.abiFilters.add(abi)
        }
        minSdk = 29
        targetSdk = 35
        versionCode = 18
        versionName = "0.15.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    val keyFile = System.getenv("BOKASHI_KEYSTORE")
    if (keyFile != null) {
        signingConfigs.create("distribution") {
            storeFile = file(keyFile)
            storePassword = System.getenv("BOKASHI_KEY_PASSWORD")
            keyAlias = "bokashi"
            keyPassword = System.getenv("BOKASHI_KEY_PASSWORD")
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("distribution")
    }
}
dependencies {
    implementation("org.opencv:opencv:4.13.0")
    implementation("androidx.media3:media3-muxer:1.9.4")
    implementation("androidx.media3:media3-container:1.9.4")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
