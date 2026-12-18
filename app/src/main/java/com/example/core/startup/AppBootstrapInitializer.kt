package com.example.core.startup

import android.content.Context
import androidx.startup.Initializer
import com.example.core.crash.GlobalCrashHandler

/**
 * Lightweight AndroidX App Startup initializer.
 * Installs the local crash handler synchronously on process start with zero
 * blocking I/O, zero network calls, and zero background service launches.
 */
class AppBootstrapInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        GlobalCrashHandler.install(context.applicationContext)
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
