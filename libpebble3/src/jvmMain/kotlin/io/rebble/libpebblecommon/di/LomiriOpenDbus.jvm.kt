package io.rebble.libpebblecommon.di

import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.annotations.DBusMemberName
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.types.Variant

@DBusInterfaceName("org.freedesktop.Application")
internal interface FreedesktopApplication : DBusInterface {
    @DBusMemberName("Open")
    fun open(
        uris: List<@JvmSuppressWildcards String>,
        platformData: Map<String, @JvmSuppressWildcards Variant<*>>,
    )
}

/**
 * Receives the URIs Lomiri opens this app with while it's already running. The first ones, which
 * start the app, are program arguments instead.
 *
 * Call this before anything else connects to the session bus: dbus-java can't build two
 * connections at once.
 */
fun receiveOpenedUris(appId: String, onOpen: (List<String>) -> Unit): AutoCloseable {
    val path = lomiriObjectPath(appId)
    val connection = buildSessionBusConnection()
    connection.exportObject(path, object : FreedesktopApplication {
        override fun getObjectPath() = path

        override fun open(uris: List<String>, platformData: Map<String, Variant<*>>) = onOpen(uris)
    })
    return connection
}

internal fun lomiriObjectPath(appId: String): String = appId.toByteArray().joinToString("", prefix = "/") {
    val character = it.toInt().toChar()
    if (character in 'a'..'z' || character in 'A'..'Z' || character in '0'..'9') {
        character.toString()
    } else {
        "_%02x".format(it)
    }
}
