package xyz.mufanc.amic.applets

import picocli.CommandLine
import xyz.mufanc.amic.activity.ActivityIntentDumper
import xyz.mufanc.amic.activity.ActivityIntentException
import xyz.mufanc.amic.misc.ActivityIntentFormatter
import java.util.concurrent.Callable

@CommandLine.Command(
    name = "dump-intent",
    description = ["Print the foreground Activity's Intent fields once. Requires root."],
    mixinStandardHelpOptions = true
)
class ActivityDump : Callable<Int> {

    private val dumper = ActivityIntentDumper()
    private val formatter = ActivityIntentFormatter()

    override fun call(): Int {
        val intent = try {
            dumper.dumpFocusedActivityIntent()
        } catch (error: ActivityIntentException) {
            System.err.println(error.message)
            return 1
        }

        println(formatter.format(intent))
        return 0
    }
}
