package com.example

import android.app.Application
import android.content.Context
import com.example.data.BibleCorpus

class SelahApplication : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        CrashLog.install(this)
    }

    override fun onCreate() {
        super.onCreate()
        CrashLog.reportPrevious(this)
        BibleCorpus.ensureLoaded(this)
    }
}
