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

    external fun startUnprivilegedWorker(args: Array<out String>): Long

    external fun closeUnprivilegedWorker(handle: Long)

    external fun exchangeWorker(handle: Long, data: Parcel, reply: Parcel)

    external fun recvWorkerRequest(data: Parcel): Boolean

    external fun sendWorkerResponse(reply: Parcel)
}
