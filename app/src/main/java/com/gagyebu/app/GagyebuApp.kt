package com.gagyebu.app

import android.app.Application
import android.content.Context
import com.gagyebu.app.data.AppDatabase
import com.gagyebu.app.data.Prefs
import com.gagyebu.app.data.Repository
import com.gagyebu.app.notify.BudgetAlerter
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
        appScope.launch {
            repo.ensureSeeded()
            runCatching { repo.ensureSavingsCategory() }
            runCatching { repo.ensureDefaultSubs() }
            runCatching { repo.runFixedItems() }
        }

        // 내역이나 예산 설정이 바뀔 때마다 예산 알림을 띄울지 확인한다.
        val alerter = BudgetAlerter(this, repo)
        appScope.launch {
            repo.changes.collect { runCatching { alerter.check() } }
        }
    }
}

val Context.repo: Repository get() = (applicationContext as GagyebuApp).repo
