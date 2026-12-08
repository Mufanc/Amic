package xyz.mufanc.amic.applets

import picocli.CommandLine

@CommandLine.Command(
    name = "activity",
    description = ["Inspect Android Activities."],
    subcommands = [
        MonitorActivityIntentsCommand::class,
        DumpActivityIntentCommand::class,
        DecodeActivityIntentCommand::class
    ],
    mixinStandardHelpOptions = true
)
class ActivityCommands : Runnable {

    @CommandLine.Spec
    private lateinit var spec: CommandLine.Model.CommandSpec

    override fun run() {
        val command = spec.commandLine()
        command.usage(command.out)
    }
}
