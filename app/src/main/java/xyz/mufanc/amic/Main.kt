package xyz.mufanc.amic

import android.os.ProcessHidden
import kotlinx.coroutines.Runnable
import picocli.CommandLine
import xyz.mufanc.amic.applets.ActivityCommands
import xyz.mufanc.amic.applets.SimpleToast
import kotlin.system.exitProcess

@CommandLine.Command(
    name = "amic",
    description = [ "Android Management Instrumentation Commands" ],
    subcommands = [
        ActivityCommands::class,
        SimpleToast::class
    ],
    mixinStandardHelpOptions = true
)
object Main : Runnable {

    @JvmStatic
    fun main(vararg args: String) {
        try {
            ProcessHidden.setArgV0("amic")

            CommandLine(this).apply {
                isCaseInsensitiveEnumValuesAllowed = true
                exitProcess(execute(*args))
            }
        } catch (err: Throwable) {
            err.printStackTrace(System.err)
        }
    }

    override fun run() {
        CommandLine.usage(this, System.out)
    }
}
