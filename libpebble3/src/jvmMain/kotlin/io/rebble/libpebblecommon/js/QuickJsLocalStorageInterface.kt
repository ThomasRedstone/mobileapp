package io.rebble.libpebblecommon.js

import io.rebble.libpebblecommon.connection.AppContext

internal class QuickJsLocalStorageInterface(
    scopedSettingsUuid: String,
    appContext: AppContext,
) : JSLocalStorageInterface(scopedSettingsUuid, appContext), QuickJsInterface {
    override val name = "localStorage"
    override val methods = mapOf<String, NativeMethod>(
        "getItem" to { args -> getItem(args.getOrNull(0)) },
        "setItem" to { args ->
            setItem(args.getOrNull(0), args.getOrNull(1))
            null
        },
        "removeItem" to { args ->
            removeItem(args.getOrNull(0))
            null
        },
        "clear" to {
            clear()
            null
        },
        "key" to { args -> args.numberOrNull(0)?.let { key(it.toDouble()) } },
        "getLength" to { getLength() },
    )

    override fun setLength(value: Int) {}
}
