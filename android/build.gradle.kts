plugins {
    id("com.android.application") version "9.3.1" apply false
    // AGP 9 compiles Kotlin itself; this pins the Kotlin version so the Compose compiler matches it.
    id("org.jetbrains.kotlin.android") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
}
