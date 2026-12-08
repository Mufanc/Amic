package xyz.mufanc.amic.misc

import xyz.mufanc.amic.activity.ActivityIntent

internal class ActivityIntentFormatter {

    fun format(activity: ActivityIntent, extras: String? = null): String = StructureBuilder().build {
        val intent = activity.intent
        append("Package: ${activity.packageName}\n")
        block("Intent") {
            append("action: ${intent.action}\n")
            append("type: ${intent.type}\n")
            append("data: ${intent.data}\n")
            append("component: ${intent.component}\n")
            append("categories: ${intent.categories}\n")
            append("flags: ${intent.flags}\n")

            extras?.let {
                append("extras: $it\n")
            }
        }
    }
}
