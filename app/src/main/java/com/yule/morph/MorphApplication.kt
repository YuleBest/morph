package com.yule.morph

import android.app.Application
import com.yule.morph.data.SettingsRepository

class MorphApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsRepository.init(this)
    }
}
