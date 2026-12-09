package xyz.mufanc.amic.applets

import picocli.CommandLine
import xyz.mufanc.amic.activity.ActivityIntentDecoder
import xyz.mufanc.amic.activity.ActivityIntentDumper
import xyz.mufanc.amic.activity.ActivityIntentException
import java.util.concurrent.Callable

@CommandLine.Command(
    name = "dump-intent",
    description = ["Print the foreground Activity's Intent fields once. Requires root."],
    mixinStandardHelpOptions = true
)
class DumpActivityIntentCommand : Callable<Int> {

    private val dumper = ActivityIntentDumper()
    private val decoder = ActivityIntentDecoder()

    override fun call(): Int {
        val intent = try {
            dumper.dumpFocusedActivityIntent()
        } catch (error: ActivityIntentException) {
            System.err.println(error.message)
            return 1
        }

        decoder.use { println(it.render(intent)) }
        return 0
    }
}
