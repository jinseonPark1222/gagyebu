package com.gagyebu.app

import android.app.Application
import android.content.Context
import com.gagyebu.app.data.AppDatabase
import com.gagyebu.app.data.Prefs
import com.gagyebu.app.data.Repository
import com.gagyebu.app.notify.BudgetAlerter
import com.gagyebu.app.sync.DriveSync
import com.gagyebu.app.widget.BudgetWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class GagyebuApp : Application() {
    lateinit var repo: Repository
        private set
    lateinit var drive: DriveSync
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        repo = Repository(AppDatabase.build(this), Prefs(this))
        drive = DriveSync(this, repo, appScope)
        drive.onAppStart()
        appScope.launch {
            repo.ensureSeeded()
            runCatching { repo.ensureSavingsCategory() }
            runCatching { repo.ensureDefaultSubs() }
            runCatching { repo.runFixedItems() }
        }

        // 내역이나 예산 설정이 바뀔 때마다 예산 알림을 띄울지 확인한다.
        val alerter = BudgetAlerter(this, repo)
        appScope.launch {
            repo.changes.collect {
                runCatching { alerter.check() }
                runCatching { BudgetWidget.refresh(this@GagyebuApp) }
                // 구글 드라이브에 연결돼 있으면 잠시 뒤 자동 백업
                drive.schedule()
            }
        }
        // 대기함 건수가 바뀌면 홈 화면 위젯도 바꾼다 (위젯을 추가한 경우만)
        appScope.launch {
            repo.pendingCount.collect { runCatching { BudgetWidget.refresh(this@GagyebuApp) } }
        }
    }
}

val Context.repo: Repository get() = (applicationContext as GagyebuApp).repo
val Context.drive: DriveSync get() = (applicationContext as GagyebuApp).drive
