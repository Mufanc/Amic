package xyz.mufanc.amic.applets

import android.app.ActivityManagerHidden
import android.app.IActivityManager
import android.app.IActivityTaskManager
import android.app.IAssistDataReceiver
import android.app.assist.AssistContent
import android.app.assist.AssistStructure
import android.content.Intent
import android.content.pm.IPackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.ServiceManager
import android.system.Os
import androidx.core.os.BundleCompat
import dalvik.system.PathClassLoader
import picocli.CommandLine
import xyz.mufanc.amic.misc.Native
import xyz.mufanc.amic.misc.StructureBuilder
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.system.exitProcess

@CommandLine.Command(name = "monitor-ex")
class ActivityMonitorEx : Runnable {

    companion object {
        private const val DUMP_DELAY = 200L
    }

    private val iam by lazy {
        IActivityManager.Stub.asInterface(ServiceManager.getService("activity"))
    }

    private val iatm by lazy {
        IActivityTaskManager.Stub.asInterface(ServiceManager.getService("activity_task"))
    }

    private val worker = HandlerThread("worker").apply { start() }
    private val handler = Handler(worker.looper)

    override fun run() {
        if (Os.getuid() != 0) {
            println("root required")
            return
        }

        iam.setActivityController(object : ActivityMonitor.Controller() {
            override fun activityStarting(intent: Intent?, pkg: String?): Boolean {
                handler.postDelayed({ dumpForegroundActivity() }, DUMP_DELAY)
                return true
            }
        }, false)

        val reader = BufferedReader(InputStreamReader(System.`in`))
        reader.use { it.readLine() }

        iam.setActivityController(null, false)
    }

    private fun dumpForegroundActivity() {
        iatm.requestAssistContextExtras(
            ActivityManagerHidden.ASSIST_CONTEXT_FULL,
            object : IAssistDataReceiver.Stub() {
                override fun onHandleAssistData(result: Bundle?) {
                    if (result == null) {
                        return
                    }

                    val content = BundleCompat.getParcelable(result, "content", AssistContent::class.java)
                    val structure = BundleCompat.getParcelable(result, "structure", AssistStructure::class.java)

                    content?.intent?.let {
                        onIntent(structure?.activityComponent?.packageName, it)
                    }
                }

                override fun onHandleAssistScreenshot(screenshot: Bitmap?) {

                }
            },
            null, null, true, true
        )
    }

    private fun onIntent(pkg: String?, intent: Intent) {
        val ipm = IPackageManager.Stub.asInterface(ServiceManager.getService("package"))
        val loader = PathClassLoader(ipm.getApplicationInfo(intent.component?.packageName, 0, 0).sourceDir, javaClass.classLoader)

        if (Native.fork() != 0) {
            return
        }

        @Suppress("DEPRECATION")
        Os.setuid(9999)

        val builder = StructureBuilder()
        val message = builder.build {
            append("Package: $pkg\n")
            block("Intent") {
                append("action: ${intent.action}\n")
                append("type: ${intent.type}\n")
                append("data: ${intent.data}\n")
                append("component: ${intent.component}\n")
                append("categories: ${intent.categories}\n")
                append("flags: ${intent.flags}\n")

                intent.extras?.let { extras ->
                    block("extras:") {
                        extras.classLoader = loader
                        for (key in extras.keySet()) {
                            @Suppress("DEPRECATION")
                            val value = extras.get(key)
                            append("$key: $value\n")
                        }
                    }
                }
            }
        }

        println(message)
        exitProcess(0)
    }
}
