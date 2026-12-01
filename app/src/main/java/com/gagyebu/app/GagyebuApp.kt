package com.gagyebu.app

import android.app.Application
import android.content.Context
import com.gagyebu.app.data.AppDatabase
import com.gagyebu.app.data.Prefs
import com.gagyebu.app.data.Repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class GagyebuApp : Application() {
    lateinit var repo: Repository
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        repo = Repository(AppDatabase.build(this), Prefs(this))
        appScope.launch { repo.ensureSeeded() }
    }
}

val Context.repo: Repository get() = (applicationContext as GagyebuApp).repo
