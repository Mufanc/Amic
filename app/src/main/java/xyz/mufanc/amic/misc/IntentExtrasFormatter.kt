package xyz.mufanc.amic.misc

import android.os.Bundle
import android.util.SparseArray
import org.json.JSONObject
import java.lang.reflect.Array as ReflectArray
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import androidx.core.util.isEmpty
import androidx.core.util.size

internal class IntentExtrasFormatter(private val classLoader: ClassLoader) {

    private val ancestors = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())

    fun format(extras: Bundle): String = StructureBuilder().build {
        value("", extras)
    }.removeSuffix("\n")

    private fun isScalar(value: Any?): Boolean =
        value == null || value is CharSequence || value is Char || value is Number || value is Boolean

    private fun scalar(value: Any?): String = when (value) {
        is CharSequence, is Char -> JSONObject.quote(value.toString())
        else -> value.toString()
    }

    private fun StructureBuilder.entry(name: String, read: () -> Any?) {
        val result = try {
            read()
        } catch (error: Exception) {
            append("$name: <error: ${error.javaClass.name}: ${error.message}>\n")
            return
        }

        value(name, result)
    }

    private fun StructureBuilder.sequence(name: String, values: Collection<*>) {
        val prefix = if (name.isEmpty()) "" else "$name: "

        if (values.all(::isScalar)) {
            append(prefix + values.joinToString(prefix = "[", postfix = "]", transform = ::scalar) + "\n")
        } else {
            block(prefix.trimEnd(), "[" to "]") {
                for (item in values) {
                    value("", item)
                }
            }
        }
    }

    private fun StructureBuilder.fields(name: String, instance: Any) {
        val prefix = if (name.isEmpty()) "" else "$name: "
        val fields = generateSequence<Class<*>>(instance.javaClass) { it.superclass }
            .takeWhile { it != Any::class.java }
            .flatMap { it.declaredFields.asSequence() }
            .filterNot { Modifier.isStatic(it.modifiers) || it.isSynthetic }
            .toList()

        if (fields.isEmpty()) {
            append("$prefix${instance.javaClass.name} {}\n")
            return
        }

        block("$prefix${instance.javaClass.name}") {
            for (field in fields) {
                entry(field.name) {
                    field.isAccessible = true
                    field.get(instance)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun StructureBuilder.value(name: String, instance: Any?) {
        val prefix = if (name.isEmpty()) "" else "$name: "

        if (instance == null || isScalar(instance)) {
            append("$prefix${scalar(instance)}\n")
            return
        }

        if (!ancestors.add(instance)) {
            append("$prefix<cycle: ${instance.javaClass.name}>\n")
            return
        }

        try {
            when (instance) {
                is Bundle -> {
                    instance.classLoader = classLoader

                    val label = if (name.isEmpty()) "" else "${prefix}Bundle "

                    if (instance.isEmpty) {
                        append("$label{}\n")
                    } else {
                        block(label.trimEnd()) {
                            for (key in instance.keySet()) {
                                entry(key) { instance.get(key) }
                            }
                        }
                    }
                }
                is Map<*, *> -> {
                    if (instance.isEmpty()) {
                        append("$prefix{}\n")
                    } else {
                        block(prefix.trimEnd()) {
                            for ((key, item) in instance) {
                                value(key.toString(), item)
                            }
                        }
                    }
                }
                is SparseArray<*> -> {
                    if (instance.isEmpty()) {
                        append("${prefix}SparseArray {}\n")
                    } else {
                        block("${prefix}SparseArray") {
                            for (index in 0 until instance.size) {
                                value(instance.keyAt(index).toString(), instance.valueAt(index))
                            }
                        }
                    }
                }
                is Collection<*> -> sequence(name, instance)
                else -> {
                    when {
                        instance.javaClass.isArray -> {
                            val values = List(ReflectArray.getLength(instance)) { ReflectArray.get(instance, it) }

                            sequence(name, values)
                        }
                        instance.javaClass.getMethod("toString").declaringClass != Any::class.java -> {
                            append("$prefix$instance\n")
                        }
                        else -> fields(name, instance)
                    }
                }
            }
        } finally {
            ancestors.remove(instance)
        }
    }
}
