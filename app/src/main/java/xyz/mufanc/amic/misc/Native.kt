package xyz.mufanc.amic.misc

import android.annotation.SuppressLint
import android.os.Parcel

@SuppressLint("UnsafeDynamicallyLoadedCode")
internal object Native {

    private const val LAUNCHER_ENV = "AMIC_LAUNCHER"

    private val launcherPath: String = requireNotNull(System.getenv(LAUNCHER_ENV)) {
        "$LAUNCHER_ENV is not set"
    }

    init {
        System.load(launcherPath)
    }

    external fun runUnprivilegedWorker(args: Array<String>, stdinFd: Int = -1): String

    external fun extractParcelData(parcel: Parcel): Int

    external fun restoreParcelData(parcel: Parcel, dataFd: Int): Int
}
