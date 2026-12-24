package io.rebble.libpebblecommon.connection.bt.ble.transport

/**
 * Keeps the LE advertisement registered only while a watch is registered on the GATT server.
 * With it up while idle, every kernel LE connect fails Busy (the controller rejects the legacy
 * advertise-disable the kernel sends first), so the watch can never reconnect.
 */
internal class AdvertisementGate(
    private val register: () -> Unit,
    private val unregister: () -> Unit,
    private val onError: (String, Throwable) -> Unit = { _, _ -> },
) {
    private val devices = mutableSetOf<String>()
    private var advertising = false

    @Synchronized
    fun deviceRegistered(id: String) {
        devices.add(id)
    }

    @Synchronized
    fun deviceUnregistered(id: String) {
        devices.remove(id)
    }

    @Synchronized
    fun sync() {
        val wanted = devices.isNotEmpty()
        if (wanted == advertising) return
        if (wanted) {
            try {
                register()
                advertising = true
            } catch (e: Exception) {
                onError("RegisterAdvertisement failed", e)
            }
        } else {
            advertising = false
            try {
                unregister()
            } catch (e: Exception) {
                onError("UnregisterAdvertisement failed", e)
            }
        }
    }

    @get:Synchronized
    val isAdvertising: Boolean get() = advertising
}
