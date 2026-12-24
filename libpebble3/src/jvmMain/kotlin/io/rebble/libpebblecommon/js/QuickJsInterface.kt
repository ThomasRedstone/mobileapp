package io.rebble.libpebblecommon.js

internal typealias NativeMethod = (args: List<Any?>) -> Any?

internal interface QuickJsInterface : AutoCloseable {
    val name: String
    val methods: Map<String, NativeMethod>

    override fun close() {}
}

internal fun List<Any?>.string(index: Int): String = getOrNull(index).toString()

internal fun List<Any?>.stringOrNull(index: Int): String? = getOrNull(index)?.toString()

internal fun List<Any?>.numberOrNull(index: Int): Number? = getOrNull(index) as? Number

internal fun List<Any?>.int(index: Int): Int =
    requireNotNull(numberOrNull(index)) { "Argument $index must be a number" }.toInt()

internal fun List<Any?>.boolean(index: Int, default: Boolean): Boolean = when (val value = getOrNull(index)) {
    is Boolean -> value
    is Number -> value.toInt() != 0
    else -> default
}
