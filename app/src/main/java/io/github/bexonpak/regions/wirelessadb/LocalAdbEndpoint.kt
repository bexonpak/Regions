package io.github.bexonpak.regions.wirelessadb

import java.net.InetAddress

internal enum class AdbServiceKind(val type: String) {
    PAIRING("_adb-tls-pairing._tcp"),
    CONNECT("_adb-tls-connect._tcp");

    fun matches(advertised: String): Boolean =
        // Android 12 NSD resolution prepends a dot to the service type.
        advertised.trimEnd('.').removeSuffix(".local").removePrefix(".") == type
}

/** Accept only advertisements of this phone. Always use loopback for subsequent connections. */
internal data class LocalAdbEndpoint(
    val kind: AdbServiceKind,
    val name: String,
    val port: Int
) {
    companion object {
        fun resolve(
            kind: AdbServiceKind, name: String, type: String, port: Int,
            host: InetAddress?, localAddresses: Set<InetAddress>
        ): LocalAdbEndpoint? {
            if (!kind.matches(type) || !name.startsWith("adb-") ||
                port !in 1..65535 || host == null ||
                host.isAnyLocalAddress || host.isMulticastAddress ||
                (!host.isLoopbackAddress && host !in localAddresses)) return null
            return LocalAdbEndpoint(kind, name, port)
        }

        fun validCode(code: String): Boolean = code.length == 6 && code.all { it in '0'..'9' }
    }
}

