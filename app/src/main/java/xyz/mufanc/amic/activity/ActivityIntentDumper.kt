package xyz.mufanc.amic.activity

import android.app.IActivityTaskManager
import android.app.IAssistDataReceiver
import android.app.assist.AssistContent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.ServiceManager
import android.system.Os
import androidx.core.os.BundleCompat
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

internal class ActivityIntentDumper {

    fun dumpFocusedActivityIntent(): ActivityIntent {
        if (Os.getuid() != 0) {
            throw ActivityIntentException("root required")
        }

        val iatm = IActivityTaskManager.Stub.asInterface(ServiceManager.getService("activity_task"))
        val task = iatm.focusedRootTaskInfo ?: throw ActivityIntentException("no focused task")

        val pending = CompletableFuture<Bundle?>()
        val receiver = object : IAssistDataReceiver.Stub() {
            override fun onHandleAssistData(result: Bundle?) {
                pending.complete(result)
            }

            override fun onHandleAssistScreenshot(screenshot: Bitmap?) {}
        }

        val requested = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA ->
                iatm.requestAssistDataForTask(receiver, task.taskId, "root", null, false)

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                iatm.requestAssistDataForTask(receiver, task.taskId, "root", null)

            else -> iatm.requestAssistDataForTask(receiver, task.taskId, "root")
        }

        if (!requested) {
            throw ActivityIntentException("could not request the foreground Activity's Intent")
        }

        val result = try {
            pending.get(5, TimeUnit.SECONDS)
        } catch (_: TimeoutException) {
            throw ActivityIntentException("timed out waiting for the foreground Activity's Intent")
        } ?: throw ActivityIntentException("no assist data received from the foreground Activity")

        val content = BundleCompat.getParcelable(result, "content", AssistContent::class.java)
        val intent = content?.intent ?: throw ActivityIntentException("the foreground Activity did not provide an Intent")

        return ActivityIntent(task.topActivity?.packageName, intent)
    }
}
