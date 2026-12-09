package xyz.mufanc.amic.activity

import android.content.pm.IPackageManager
import android.os.Parcel
import android.os.ServiceManager
import xyz.mufanc.amic.misc.ActivityIntentFormatter
import xyz.mufanc.amic.misc.UnprivilegedWorker
import java.io.Closeable

internal class ActivityIntentDecoder : Closeable {

    private val formatter = ActivityIntentFormatter()
    private var worker: UnprivilegedWorker? = null

    @Synchronized
    fun render(activity: ActivityIntent): String {
        val decoded = try {
            decode(activity)
        } catch (error: Exception) {
            close()
            System.err.println("could not decode the Intent extras: ${error.message}")
            null
        }

        return decoded ?: formatter.format(activity)
    }

    @Synchronized
    override fun close() {
        worker?.close()
        worker = null
    }

    private fun decode(activity: ActivityIntent): String? {
        if (activity.intent.extras == null) {
            return null
        }

        val component = activity.intent.component
            ?: throw ActivityIntentException("the Intent has no component")
        val apkPaths = applicationApkPaths(component.packageName)
            ?: throw ActivityIntentException("could not resolve the APK of ${component.packageName}")

        val data = Parcel.obtain()
        val reply = Parcel.obtain()

        try {
            data.writeString(apkPaths)
            data.writeString(activity.packageName)
            activity.intent.writeToParcel(data, 0)

            val current = worker ?: UnprivilegedWorker.start("activity", "decode-intent").also {
                worker = it
            }

            current.exchange(data, reply)

            return requireNotNull(reply.readString()) { "worker returned no text" }
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun applicationApkPaths(packageName: String): String? {
        val ipm = IPackageManager.Stub.asInterface(ServiceManager.getService("package"))
        val info = ipm.getApplicationInfo(packageName, 0L, 0) ?: return null
        val paths = listOf(info.sourceDir) + (info.splitSourceDirs?.asList() ?: emptyList())

        return paths.joinToString(":")
    }
}
