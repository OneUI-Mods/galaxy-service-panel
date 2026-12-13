package net.ryuya_dev.galaxyservicepanel

import android.app.Application
import com.google.android.material.color.DynamicColors

class ModuleApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DynamicColors.applyToActivitiesIfAvailable(this)
        FrameworkServiceConnection.register(this)
    }
}
