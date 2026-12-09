package xyz.mufanc.amic.applets

import android.content.Intent
import android.os.Parcel
import android.os.SystemClock
import dalvik.system.PathClassLoader
import picocli.CommandLine
import xyz.mufanc.amic.activity.ActivityIntent
import xyz.mufanc.amic.misc.ActivityIntentFormatter
import xyz.mufanc.amic.misc.IntentExtrasFormatter
import xyz.mufanc.amic.misc.ParcelCreatorCache
import xyz.mufanc.amic.misc.WorkerLoop
import java.io.Closeable
import java.util.LinkedHashMap
import java.util.concurrent.Callable

@CommandLine.Command(
    name = "decode-intent",
    description = ["Decode Intent requests from standard input until EOF."],
    hidden = true,
    mixinStandardHelpOptions = true
)
class DecodeActivityIntentCommand : Callable<Int> {

    private companion object {
        const val MAX_PACKAGE_CONTEXTS = 12
        const val CONTEXT_IDLE_MILLIS = 3 * 60 * 1000L
    }

    private class PackageContext(
        private val classLoader: ClassLoader,
        var lastAccessMillis: Long
    ) : Closeable {

        val formatter = IntentExtrasFormatter(classLoader)

        override fun close() {
            ParcelCreatorCache.remove(classLoader)
        }
    }

    private val formatter = ActivityIntentFormatter()
    private val contexts = LinkedHashMap<String, PackageContext>(MAX_PACKAGE_CONTEXTS, 0.75f, true)

    override fun call(): Int = WorkerLoop.run(::decode)

    private fun decode(data: Parcel, reply: Parcel) {
        val apkPaths = requireNotNull(data.readString()) { "request has no APK paths" }
        val packageName = data.readString()
        val intent = Intent.CREATOR.createFromParcel(data)
        val context = packageContext(apkPaths)
        val extras = intent.extras?.let(context.formatter::format)
        val activity = ActivityIntent(packageName, intent)

        reply.writeString(formatter.format(activity, extras))
    }

    private fun packageContext(apkPaths: String): PackageContext {
        val now = SystemClock.elapsedRealtime()

        // Worker callbacks are serial, so evicted loaders have no active decode calls.
        contexts.entries.removeAll {
            if (now - it.value.lastAccessMillis >= CONTEXT_IDLE_MILLIS) {
                it.value.close()
                true
            } else {
                false
            }
        }

        contexts[apkPaths]?.let {
            it.lastAccessMillis = now
            return it
        }

        val classLoader = PathClassLoader(apkPaths, Intent::class.java.classLoader)
        val context = PackageContext(classLoader, now)

        contexts[apkPaths] = context

        if (contexts.size > MAX_PACKAGE_CONTEXTS) {
            contexts.remove(contexts.keys.first())!!.close()
        }

        return context
    }
}
