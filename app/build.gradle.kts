plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val appVersionCode = providers.gradleProperty("MIJIA_VERSION_CODE").get().toInt()
val appVersionName = providers.gradleProperty("MIJIA_VERSION_NAME").get()

android {
    namespace = "com.mijia.mcp"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.mijia.mcp"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
    }

    sourceSets {
        getByName("main") {
            manifest.srcFile("AndroidManifest.xml")
            java.setSrcDirs(listOf("src"))
            kotlin.setSrcDirs(listOf("src"))
            res.setSrcDirs(listOf("res"))
            jniLibs.setSrcDirs(listOf("lib"))
        }
        getByName("test") {
            java.setSrcDirs(listOf("tests/java"))
            kotlin.setSrcDirs(listOf("tests/kotlin"))
        }
    }

    buildFeatures {
        buildConfig = true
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
            if (!signingFile.isNullOrBlank()) {
                storeFile = file(signingFile)
            }
            storePassword = System.getenv("MIJIA_RELEASE_STORE_PASSWORD") ?: "android"
            keyAlias = System.getenv("MIJIA_RELEASE_KEY_ALIAS") ?: "mijia"
            keyPassword = System.getenv("MIJIA_RELEASE_KEY_PASSWORD") ?: "android"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
            )
            val releaseStore = signingConfigs.getByName("release").storeFile
            val allowDebugSigning = providers.gradleProperty("allowDebugReleaseSigning")
                .map { it.toBoolean() }
                .getOrElse(false)
            val buildsRelease = gradle.startParameter.taskNames.any {
                it.contains("Release", ignoreCase = true)
            }
            signingConfig = when {
                releaseStore != null -> signingConfigs.getByName("release")
                allowDebugSigning -> signingConfigs.getByName("debug")
                buildsRelease -> throw GradleException(
                    "缺少发布证书：请设置 MIJIA_RELEASE_KEYSTORE / MIJIA_RELEASE_STORE_PASSWORD / " +
                        "MIJIA_RELEASE_KEY_ALIAS / MIJIA_RELEASE_KEY_PASSWORD，" +
                        "或在非发布构建中显式传入 -PallowDebugReleaseSigning=true"
                )
                else -> signingConfigs.getByName("debug")
            }
        }
    }
}

dependencies {
    // Miuix 0.9.4 selects its Android variant from Maven metadata. It brings in
    // miuix-core, miuix-squircle, and the matching Compose 1.12.0 runtime.
    implementation("top.yukonga.miuix.kmp:miuix-ui:0.9.4")

    // ComponentActivity provides lifecycle owners for ComposeView without
    // pulling AndroidX Compose's separate activity-compose runtime.
    implementation("androidx.activity:activity:1.12.4")

    testImplementation("junit:junit:4.13.2")
}
