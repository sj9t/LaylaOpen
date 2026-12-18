package com.laylaopen

import android.app.Application
import com.laylaopen.data.ai.LlamaBridge

/** Application entry point: warms up the native llama.cpp runtime and its dynamic CPU backends. */
class LaylaApp : Application() {

    override fun onCreate() {
        super.onCreate()
        if (LlamaBridge.ensureLoaded()) {
            runCatching { LlamaBridge.init(applicationInfo.nativeLibraryDir) }
        }
    }
}
