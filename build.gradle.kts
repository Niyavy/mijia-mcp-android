plugins {
    id("com.android.application") version "9.2.0" apply false
    // AGP 9 provides built-in Kotlin; the Compose compiler plugin pins KGP to this version.
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20" apply false
}
