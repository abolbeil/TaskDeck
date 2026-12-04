package com.visualtasks.deck

import android.app.Application
import android.os.StrictMode
import com.visualtasks.deck.work.DailyRolloverWorker

class TaskDeckApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            // Debug builds fail loudly on main-thread disk I/O or leaked resources.
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder().detectDiskReads().detectDiskWrites().detectNetwork().penaltyLog().build(),
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder().detectLeakedClosableObjects().detectActivityLeaks().penaltyLog().build(),
            )
        }
        DailyRolloverWorker.schedule(this)
    }
}
