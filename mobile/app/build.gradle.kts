import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Fixed debug key: GitHub Actions ka har runner apni nayi debug key banata
// hai, isliye bina iske har naya APK purane ke upar install nahi hota aur
// uninstall karne par login ud jata hai. Ye sirf test/debug key hai
// (repo me base64 text ke roop me hai, kyunki snapshot push binary nahi
// leta); asal release ke liye alag private key lagegi.
val debugKeystoreFile = layout.buildDirectory.file("debug-keystore.p12").get().asFile
val debugKeystoreB64 = file("debug-keystore.p12.b64")
if (debugKeystoreB64.exists()) {
    debugKeystoreFile.parentFile.mkdirs()
    val encoded = debugKeystoreB64.readText().replace("\\s".toRegex(), "")
    debugKeystoreFile.writeBytes(Base64.getDecoder().decode(encoded))
}

android {
    namespace = "com.muse4ai.mobiletest"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.muse4ai.mobiletest"
        minSdk = 26
        targetSdk = 34
        versionCode = 27
        versionName = "1.17-saaf-order"
    }

    signingConfigs {
        getByName("debug") {
            if (debugKeystoreFile.exists()) {
                storeFile = debugKeystoreFile
                storeType = "PKCS12"
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // Multi-profile WebView: har employee ka alag sign-in session.
    implementation("androidx.webkit:webkit:1.12.1")
}
