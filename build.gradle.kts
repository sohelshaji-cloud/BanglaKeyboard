plugins {
    id("com.android.application") version "8.5.2"
    id("org.jetbrains.kotlin.android") version "1.9.24"
}
android {
    namespace = "com.bangla.keyboard"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.bangla.keyboard"
        minSdk = 24
        targetSdk = 34
        versionCode = 32
        versionName = "5.8"
    }
    // Fixed debug key committed in the repo, so every CI build is signed with
    // the same certificate and new APKs install over old ones without wiping data.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
            storeType = "JKS"
        }
    }
    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    sourceSets {
        getByName("main") {
            manifest.srcFile("AndroidManifest.xml")
            java.setSrcDirs(listOf("src"))
            kotlin.setSrcDirs(listOf("src"))
            res.setSrcDirs(listOf("res"))
        }
        getByName("test") {
            java.setSrcDirs(listOf("test"))
            kotlin.setSrcDirs(listOf("test"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    // The Android SDK ships org.json as a stub that throws in JVM unit tests; this puts
    // a real implementation on the test classpath so Gemini.pickModel can be tested.
    testImplementation("org.json:json:20240303")
}
