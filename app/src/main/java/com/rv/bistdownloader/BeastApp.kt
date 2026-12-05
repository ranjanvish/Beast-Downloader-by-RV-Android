package com.rv.bistdownloader
import android.app.Application
class BeastApp: Application() { override fun onCreate() { super.onCreate(); Store.init(this); Thread({runCatching{Engine.init(this)}}, "media-engine-preparation").start() } }
