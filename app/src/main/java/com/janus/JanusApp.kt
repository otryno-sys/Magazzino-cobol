package com.janus

import android.app.Application
import com.janus.core.CognitiveCore

class JanusApp : Application() {
    lateinit var core: CognitiveCore
        private set

    override fun onCreate() {
        super.onCreate()
        core = CognitiveCore(this)
    }
}
