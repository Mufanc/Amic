package xyz.mufanc.amic.misc

import android.os.Parcel
import java.io.Closeable

internal class UnprivilegedWorker private constructor(private var handle: Long) : Closeable {

    companion object {
        fun start(vararg args: String): UnprivilegedWorker =
            UnprivilegedWorker(Native.startUnprivilegedWorker(args))
    }

    @Synchronized
    fun exchange(data: Parcel, reply: Parcel) {
        check(handle != 0L) { "worker is closed" }

        try {
            Native.exchangeWorker(handle, data, reply)
        } catch (error: Exception) {
            close()
            throw error
        }
    }

    @Synchronized
    override fun close() {
        val current = handle

        handle = 0L

        if (current != 0L) {
            Native.closeUnprivilegedWorker(current)
        }
    }
}
