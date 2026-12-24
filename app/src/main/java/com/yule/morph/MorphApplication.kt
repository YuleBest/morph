package com.yule.morph

import android.app.Application
import com.yule.morph.data.SettingsRepository
import com.yule.morph.job.TaskQueueRepository

class MorphApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsRepository.init(this)
        TaskQueueRepository.init(this)
    }
}
