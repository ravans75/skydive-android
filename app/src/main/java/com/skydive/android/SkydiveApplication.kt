package com.skydive.android

import android.app.Application
import com.skydive.android.agent.SkydiveAgentEngine
import com.skydive.android.auth.GoogleOAuthManager
import com.skydive.android.capture.ScreenCaptureManager
import com.skydive.android.data.ActivityLogRepository
import com.skydive.android.data.SettingsRepository

class SkydiveApplication : Application() {

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var activityLogRepository: ActivityLogRepository
        private set

    lateinit var captureManager: ScreenCaptureManager
        private set

    lateinit var googleOAuthManager: GoogleOAuthManager
        private set

    lateinit var engine: SkydiveAgentEngine
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        activityLogRepository = ActivityLogRepository()
        captureManager = ScreenCaptureManager(this)
        googleOAuthManager = GoogleOAuthManager(this)
        engine = SkydiveAgentEngine(
            context = this,
            settingsRepo = settingsRepository,
            logRepo = activityLogRepository,
            captureManager = captureManager,
            googleOAuthManager = googleOAuthManager
        )
    }

    override fun onTerminate() {
        engine.release()
        super.onTerminate()
    }
}
