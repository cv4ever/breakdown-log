buildscript {
    // AGP's built-in Kotlin defaults to 2.2; litertlm-android 0.19 needs 2.4 metadata.
    dependencies { classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.20") }
}

plugins {
    id("com.android.application") version "9.4.0" apply false
}
