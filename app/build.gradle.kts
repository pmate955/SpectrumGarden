plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "hu.ha8mz.usbspectrometer"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "hu.ha8mz.usbspectrometer"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    implementation("com.github.jiangdongguo.AndroidUSBCamera:libausbc:3.2.5") {
        isTransitive = false
    }
    implementation("com.github.jiangdongguo.AndroidUSBCamera:libnative:3.2.5") {
        isTransitive = false
    }
    implementation("com.github.jiangdongguo.AndroidUSBCamera:libuvc:3.2.5") {
        isTransitive = false
    }
    implementation("com.github.jiangdongguo.AndroidUSBCamera:libuvccommon:3.2.5") {
        isTransitive = false
    }
    implementation("com.elvishew:xlog:1.11.0")
    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}