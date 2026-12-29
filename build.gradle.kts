plugins {
    id("com.android.library") version "9.5.3" apply false
    // Not applied anywhere: the Android plugin compiles Kotlin itself, and this
    // sets the version it uses. 2.4 is the last that can still build for apps
    // on Kotlin 2.0 (see localizeme/build.gradle.kts); 2.5 refuses to.
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    id("com.vanniktech.maven.publish") version "0.37.0" apply false
}
