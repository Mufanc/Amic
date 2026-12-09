package xyz.mufanc.amic.misc

import android.os.Parcel
import android.system.Os

internal object WorkerLoop {

    fun run(handler: (data: Parcel, reply: Parcel) -> Unit): Int {
        check(Os.getuid() == 9999) { "Worker loop requires UID 9999" }

        // The Rust writer owns protocol stdout; application Java output goes to stderr.
        System.setOut(System.err)

        try {
            while (true) {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()

                try {
                    if (!Native.recvWorkerRequest(data)) {
                        return 0
                    }

                    handler(data, reply)
                    Native.sendWorkerResponse(reply)
                } finally {
                    reply.recycle()
                    data.recycle()
                }
            }
        } catch (error: Throwable) {
            error.printStackTrace(System.err)
            return 1
        }
    }
}
