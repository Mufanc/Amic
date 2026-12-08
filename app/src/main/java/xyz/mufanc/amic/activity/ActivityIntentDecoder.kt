package xyz.mufanc.amic.activity

import android.content.Intent
import android.content.pm.IPackageManager
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.ServiceManager
import xyz.mufanc.amic.misc.ActivityIntentFormatter
import xyz.mufanc.amic.misc.Native

internal class ActivityIntentDecoder {

    private val formatter = ActivityIntentFormatter()

    fun render(activity: ActivityIntent): String {
        val decoded = try {
            decode(activity)
        } catch (error: Exception) {
            System.err.println("could not decode the Intent extras: ${error.message}")
            null
        }

        return decoded ?: formatter.format(activity)
    }

    private fun decode(activity: ActivityIntent): String? {
        if (activity.intent.extras == null) {
            return null
        }

        val component = activity.intent.component
            ?: throw ActivityIntentException("the Intent has no component")
        val apkPaths = applicationApkPaths(component.packageName)
            ?: throw ActivityIntentException("could not resolve the APK of ${component.packageName}")
        val args = buildList {
            addAll(listOf("activity", "decode-intent", "--apk-paths", apkPaths))

            activity.packageName?.let {
                addAll(listOf("--package", it))
            }
        }.toTypedArray()

        return ParcelFileDescriptor.adoptFd(extractParcelData(activity.intent)).use { data ->
            Native.runUnprivilegedWorker(args, data.fd)
        }
    }

    private fun extractParcelData(intent: Intent): Int {
        val parcel = Parcel.obtain()

        try {
            intent.writeToParcel(parcel, 0)

            return Native.extractParcelData(parcel)
        } finally {
            parcel.recycle()
        }
    }

    private fun applicationApkPaths(packageName: String): String? {
        val ipm = IPackageManager.Stub.asInterface(ServiceManager.getService("package"))
        val info = ipm.getApplicationInfo(packageName, 0L, 0) ?: return null
        val paths = listOf(info.sourceDir) + (info.splitSourceDirs?.asList() ?: emptyList())

        return paths.joinToString(":")
    }
}
