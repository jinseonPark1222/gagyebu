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
    lateinit var lock: com.gagyebu.app.security.AppLock
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        repo = Repository(AppDatabase.build(this), Prefs(this))
        drive = DriveSync(this, repo, appScope)
        lock = com.gagyebu.app.security.AppLock(this)
        drive.onAppStart()
        appScope.launch {
            repo.ensureSeeded()
            runCatching { repo.ensureSavingsCategory() }
            runCatching { repo.ensureDefaultSubs() }
            runCatching { repo.runFixedItems() }
            // 버린 지 30일 지난 알림은 지운다
            runCatching { repo.purgeOldDiscarded() }
            // 달마다 결산: 앱을 열 때 한 번 확인 + 백그라운드로 하루 두 번 확인
            runCatching { com.gagyebu.app.notify.MonthlyReport.check(this@GagyebuApp, repo) }
        }
        runCatching { com.gagyebu.app.notify.MonthlyReport.schedule(this) }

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
val Context.appLock: com.gagyebu.app.security.AppLock get() = (applicationContext as GagyebuApp).lock
