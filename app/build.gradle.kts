plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.mijia.mcp"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.mijia.mcp"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "1.0.6"
    }

    sourceSets {
        getByName("main") {
            manifest.srcFile("AndroidManifest.xml")
            java.setSrcDirs(listOf("src"))
            kotlin.setSrcDirs(listOf("src"))
            res.setSrcDirs(listOf("res"))
            jniLibs.setSrcDirs(listOf("lib"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols += "**/libmijiaexec.so"
        }
    }

    signingConfigs {
        create("release") {
            val signingFile = System.getenv("MIJIA_RELEASE_KEYSTORE")
            if (!signingFile.isNullOrBlank()) storeFile = file(signingFile)
            storePassword = System.getenv("MIJIA_RELEASE_STORE_PASSWORD") ?: "android"
            keyAlias = System.getenv("MIJIA_RELEASE_KEY_ALIAS") ?: "mijia"
            keyPassword = System.getenv("MIJIA_RELEASE_KEY_PASSWORD") ?: "android"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }
}

dependencies {
    implementation("top.yukonga.miuix.kmp:miuix-ui:0.9.4")
    implementation("androidx.activity:activity:1.12.4")
}
