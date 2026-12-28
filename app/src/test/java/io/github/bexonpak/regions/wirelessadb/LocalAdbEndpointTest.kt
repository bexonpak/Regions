package io.github.bexonpak.regions.wirelessadb

import java.net.InetAddress
import org.junit.Assert.*
import org.junit.Test

class LocalAdbEndpointTest {
    private val own = InetAddress.getByName("192.168.1.20")
    private val other = InetAddress.getByName("192.168.1.30")
    private val locals = setOf(own)

    @Test fun acceptsOnlyLocalPairingAndConnectServices() {
        val p = AdbServiceKind.PAIRING
        val c = AdbServiceKind.CONNECT
        assertEquals(45678, LocalAdbEndpoint.resolve(p, "adb-phone", "_adb-tls-pairing._tcp.local.", 45678, own, locals)?.port)
        assertEquals(54321, LocalAdbEndpoint.resolve(c, "adb-phone", "_adb-tls-connect._tcp.", 54321, own, locals)?.port)
        assertNull(LocalAdbEndpoint.resolve(p, "adb-other", p.type, 45678, other, locals))
        assertNull(LocalAdbEndpoint.resolve(c, "adb-other", c.type, 54321, other, locals))
    }

    @Test fun acceptsLegacyResolvedServiceTypesWithoutWeakeningHostValidation() {
        val p = AdbServiceKind.PAIRING
        val c = AdbServiceKind.CONNECT
        assertEquals(45678, LocalAdbEndpoint.resolve(p, "adb-phone", "._adb-tls-pairing._tcp", 45678, own, locals)?.port)
        assertEquals(54321, LocalAdbEndpoint.resolve(c, "adb-phone", "._adb-tls-connect._tcp", 54321, own, locals)?.port)
        assertNull(LocalAdbEndpoint.resolve(p, "adb-other", "._adb-tls-pairing._tcp", 45678, other, locals))
        assertNull(LocalAdbEndpoint.resolve(c, "adb-phone", "._adb-tls-pairing._tcp", 54321, own, locals))
        assertNull(LocalAdbEndpoint.resolve(p, "adb-phone", ".._adb-tls-pairing._tcp", 45678, own, locals))
    }

    @Test fun rejectsWrongServiceAndInvalidPorts() {
        val p = AdbServiceKind.PAIRING
        assertNull(LocalAdbEndpoint.resolve(p, "adb-phone", "_adb._tcp", 5555, own, locals))
        assertNull(LocalAdbEndpoint.resolve(p, "studio-qr", p.type, 45678, own, locals))
        for (port in listOf(-1, 0, 65536)) assertNull(LocalAdbEndpoint.resolve(p, "adb-phone", p.type, port, own, locals))
        assertNull(LocalAdbEndpoint.resolve(p, "adb-phone", p.type, 5555, null, locals))
    }

    @Test fun pairingCodeKeepsLeadingZeroAndRejectsOtherInput() {
        assertTrue(LocalAdbEndpoint.validCode("012345"))
        for (code in listOf("", "12345", "1234567", "１２３４５６", "1234a6", "12 456")) {
            assertFalse(LocalAdbEndpoint.validCode(code))
        }
    }
}

