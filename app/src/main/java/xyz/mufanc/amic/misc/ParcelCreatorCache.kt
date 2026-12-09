package xyz.mufanc.amic.misc

import android.annotation.SuppressLint
import android.os.Build
import android.os.Parcel

@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
internal object ParcelCreatorCache {

    private val creators = cache("mCreators")
    private val pairedCreators = if (Build.VERSION.SDK_INT >= 34) cache("sPairedCreators") else null

    fun remove(classLoader: ClassLoader) {
        synchronized(pairedCreators ?: creators) {
            pairedCreators?.remove(classLoader)
            creators.remove(classLoader)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun cache(name: String): MutableMap<ClassLoader, *> {
        val field = Parcel::class.java.getDeclaredField(name)

        field.isAccessible = true

        return field.get(null) as MutableMap<ClassLoader, *>
    }
}
