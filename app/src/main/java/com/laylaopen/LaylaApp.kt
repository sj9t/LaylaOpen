package com.laylaopen

import android.app.Application

/**
 * Application entry point and process-level dependency holder.
 *
 * Native runtimes are deliberately loaded lazily by the engines that need them (on a background
 * thread) instead of during Application.onCreate. This keeps process startup fast and ensures a
 * broken/unsupported native library can never take down the whole app before its UI is shown.
 * Sharing one [AppContainer] avoids duplicate databases, TTS engines and native model instances.
 */
class LaylaApp : Application() {

    val container: AppContainer by lazy { AppContainer(this) }
}
