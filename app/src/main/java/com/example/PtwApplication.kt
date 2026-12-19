package com.example

import android.app.Application
import com.example.core.diagnostics.CrashAndDiagLogger
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class PtwApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashAndDiagLogger.install(this, BuildConfig.VERSION_NAME)
    }
}
