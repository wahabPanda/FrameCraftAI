package com.framecraft.ai

import android.app.Application
import com.framecraft.ai.di.AppContainer

class FrameCraftApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
