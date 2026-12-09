package xyz.mufanc.amic.applets

import android.system.Os
import picocli.CommandLine
import xyz.mufanc.amic.activity.ActivityIntent
import xyz.mufanc.amic.activity.ActivityIntentDecoder
import xyz.mufanc.amic.activity.ActivityIntentDumper
import xyz.mufanc.amic.activity.ActivityIntentException
import xyz.mufanc.amic.activity.ActivityIntentMonitor
import xyz.mufanc.amic.misc.ActivityIntentFormatter
import java.util.concurrent.Callable

@CommandLine.Command(
    name = "monitor-intents",
    description = ["Print Intent fields as Activities start."],
    mixinStandardHelpOptions = true
)
class MonitorActivityIntentsCommand : Callable<Int> {

    private companion object {
        // shortcut: sample after a fixed delay, use transition completion for exact launch pairing
        const val DUMP_DELAY_MILLIS = 200L
    }

    private val dumper = ActivityIntentDumper()
    private val decoder = ActivityIntentDecoder()
    private val formatter = ActivityIntentFormatter()

    @CommandLine.Option(
        names = ["--dump"],
        description = ["Dump the foreground Activity's Intent after launch events. Requires root."]
    )
    private var dump = false

    override fun call(): Int {
        if (dump && Os.getuid() != 0) {
            System.err.println("root required")
            return 1
        }

        val delayMillis = if (dump) DUMP_DELAY_MILLIS else 0L
        val monitor = ActivityIntentMonitor(delayMillis, this::onLaunch)

        decoder.use {
            monitor.use {
                System.`in`.bufferedReader().use { reader -> reader.readLine() }
            }
        }

        return 0
    }

    private fun onLaunch(launch: ActivityIntent) {
        if (!dump) {
            println(formatter.format(launch))
            return
        }

        val activity = try {
            dumper.dumpFocusedActivityIntent()
        } catch (error: ActivityIntentException) {
            System.err.println(error.message)
            return
        }

        println(decoder.render(activity))
    }
}
