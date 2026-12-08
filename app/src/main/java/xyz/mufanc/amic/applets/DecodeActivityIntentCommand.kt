package xyz.mufanc.amic.applets

import android.content.Intent
import android.os.Bundle
import android.os.Parcel
import android.system.Os
import android.system.OsConstants.STDIN_FILENO
import dalvik.system.PathClassLoader
import picocli.CommandLine
import xyz.mufanc.amic.activity.ActivityIntent
import xyz.mufanc.amic.misc.ActivityIntentFormatter
import xyz.mufanc.amic.misc.IntentExtrasFormatter
import xyz.mufanc.amic.misc.Native
import java.util.concurrent.Callable

@CommandLine.Command(
    name = "decode-intent",
    description = ["Decode Intent parcel data from standard input."],
    hidden = true,
    mixinStandardHelpOptions = true
)
class DecodeActivityIntentCommand : Callable<Int> {

    private val formatter = ActivityIntentFormatter()

    @CommandLine.Option(names = ["--apk-paths"], required = true)
    private lateinit var apkPaths: String

    @CommandLine.Option(names = ["--package"])
    private var packageName: String? = null

    override fun call(): Int {
        return try {
            check(Os.getuid() == 9999) { "Intent decoding requires a worker with UID 9999" }
            decode()
            0
        } catch (error: Throwable) {
            error.printStackTrace(System.err)
            1
        }
    }

    private fun decode() {
        val frame = Parcel.obtain()

        try {
            val status = Native.restoreParcelData(frame, STDIN_FILENO)

            check(status == 0) { "could not restore the Intent parcel: $status" }

            val intent = Intent.CREATOR.createFromParcel(frame)
            val extras = intent.extras?.let(::readExtras)
            val activity = ActivityIntent(packageName, intent)

            print(formatter.format(activity, extras))
        } finally {
            frame.recycle()
        }
    }

    private fun readExtras(extras: Bundle): String {
        val classLoader = PathClassLoader(apkPaths, javaClass.classLoader)

        return IntentExtrasFormatter(classLoader).format(extras)
    }
}
