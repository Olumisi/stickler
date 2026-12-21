package com.isedalabs.stickler.wear

import android.app.Application
import com.isedalabs.stickler.wear.reminder.WatchReminder
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class SticklerWearApp : Application() {
    override fun onCreate() {
        super.onCreate()
        WatchReminder.createChannels(this)
    }
}
