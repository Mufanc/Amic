package xyz.mufanc.amic.activity

import android.app.IActivityController
import android.app.IActivityManager
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.ServiceManager
import java.io.Closeable

internal class ActivityIntentMonitor(
    private val delayMillis: Long,
    private val onIntent: (ActivityIntent) -> Unit
) : IActivityController.Stub(), Closeable {

    private val iam = IActivityManager.Stub.asInterface(ServiceManager.getService("activity"))
    private val worker = HandlerThread("amic-amon").apply { start() }
    private val handler = Handler(worker.looper)

    init {
        try {
            iam.setActivityController(this, false)
        } catch (error: Exception) {
            worker.quit()
            throw error
        }
    }

    override fun close() {
        try {
            iam.setActivityController(null, false)
        } finally {
            worker.quit()
            worker.join()
        }
    }

    override fun activityStarting(intent: Intent?, pkg: String?): Boolean {
        if (intent != null && pkg != null) {
            val activity = ActivityIntent(pkg, intent)

            // Deliver off Binder so consumers can safely call back into ActivityTaskManager.
            handler.postDelayed({ onIntent(activity) }, delayMillis)
        }

        return true
    }

    override fun activityResuming(pkg: String?): Boolean {
        return true
    }

    override fun appCrashed(processName: String?, pid: Int, shortMsg: String?, longMsg: String?, timeMillis: Long, stackTrace: String?): Boolean {
        return true
    }

    override fun appEarlyNotResponding(processName: String?, pid: Int, annotation: String?): Int {
        return 0
    }

    override fun appNotResponding(processName: String?, pid: Int, processStats: String?): Int {
        return 0
    }

    override fun systemNotResponding(msg: String?): Int {
        return -1
    }
}
