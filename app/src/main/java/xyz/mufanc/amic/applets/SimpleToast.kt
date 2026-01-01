package xyz.mufanc.amic.applets

import android.app.INotificationManager
import android.os.Binder
import android.os.ServiceManager
import android.system.Os
import android.widget.Toast
import picocli.CommandLine

@CommandLine.Command(name = "toast")
class SimpleToast : Runnable {

    @CommandLine.Parameters(paramLabel = "<message>")
    private lateinit var message: String

    override fun run() {
        val inm = INotificationManager.Stub.asInterface(ServiceManager.getService("notification"))
        val pkg = when (Os.geteuid()) {
            0 -> "root"
            1000 -> "android"
            2000 -> "com.android.shell"
            else -> throw IllegalStateException("unsupported calling uid")
        }

        inm.enqueueTextToast(pkg, Binder(), message, Toast.LENGTH_SHORT, false, 0, null)
    }
}
