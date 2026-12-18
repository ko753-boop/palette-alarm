package com.palettealarm.app

import android.app.Application
import com.palettealarm.app.alarm.AlarmNotificationHelper
import com.palettealarm.app.alarm.AlarmScheduler
import com.palettealarm.app.data.repository.AppDataRepository

class PaletteAlarmApp : Application() {

    lateinit var repository: AppDataRepository
        private set

    lateinit var scheduler: AlarmScheduler
        private set

    override fun onCreate() {
        super.onCreate()
        repository = AppDataRepository(this)
        scheduler = AlarmScheduler(this)
        AlarmNotificationHelper.ensureChannels(this)
    }
}
