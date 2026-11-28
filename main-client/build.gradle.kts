plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val freerdpInstallRoot = providers.gradleProperty("FREERDP_INSTALL_ROOT")
    .orElse(providers.environmentVariable("FREERDP_INSTALL_ROOT"))
    .orElse("freerdp-media-install")

android {
    namespace = "com.wingrdp.main"
    compileSdk = 34
    ndkVersion = "26.3.11579264"

    defaultConfig {
        applicationId = "com.wingrdp.main"
        minSdk = 28
        targetSdk = 34
        versionCode = 2
        versionName = "0.2.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    defaultConfig {
        ndk {
            abiFilters += "arm64-v8a"  // LG Wing は arm64 のみ
        }
        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DFREERDP_INSTALL_ROOT=${rootProject.file(freerdpInstallRoot).absolutePath}"
                )
            }
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.security:security-crypto:1.1.0")
}
