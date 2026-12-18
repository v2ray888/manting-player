package com.manting.player

import android.app.Application
import com.manting.player.js.LxRuntime

class ManTingApp : Application() {
    override fun onCreate() {
        super.onCreate()
        LxRuntime.init(this)
    }
}
