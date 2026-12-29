import io.rebble.libpebblecommon.connection.bt.ble.transport.impl.BluezDbus_jvmKt;
import org.freedesktop.dbus.connections.impl.DBusConnection;
import org.freedesktop.dbus.interfaces.DBus;

/** Run on a private bus with DBUS_SYSTEM_BUS_ADDRESS set by dbus-run-session. */
public final class SystemBusOwnershipProbe {
    public static void main(String[] args) throws Exception {
        if (System.getenv("DBUS_SYSTEM_BUS_ADDRESS") == null) {
            throw new IllegalStateException("Use a private test bus, not the host system bus");
        }
        DBusConnection server = BluezDbus_jvmKt.buildSystemBusConnection();
        try {
            for (int i = 0; i < 5; i++) {
                DBusConnection attempt = BluezDbus_jvmKt.buildSystemBusConnection();
                // WatchManager invokes both disconnect() and close() during failure cleanup.
                attempt.disconnect();
                attempt.disconnect();
                String busId = server.getRemoteObject(
                    "org.freedesktop.DBus", "/org/freedesktop/DBus", DBus.class).GetId();
                if (!server.isConnected() || busId.isEmpty()) {
                    throw new AssertionError("Watch cleanup disconnected the GATT server");
                }
            }
            System.out.println("PASS: five double-cleanups leave the server connection usable");
        } finally {
            server.disconnect();
        }
    }
}
