package com.lidesheng.hyperlyric

/**
 * Build identity for the vendored HyperLyric engine.
 *
 * The upstream code reads [APPLICATION_ID], [VERSION_NAME] and [VERSION_CODE] from the
 * generated BuildConfig of the standalone app. Inside HyperCeiler the engine lives in the
 * LSPosed module APK, so resources and package lookups must target HyperCeiler's own module
 * package instead of a separately installed HyperLyric app.
 */
object BuildConfig {
    const val APPLICATION_ID: String = "com.sevtinge.hyperceiler"
    const val VERSION_CODE: Int = 1947
    const val VERSION_NAME: String = "8.2-hyperceiler"
}
