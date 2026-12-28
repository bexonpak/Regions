package io.github.bexonpak.regions.wirelessadb

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import io.github.muntashirakon.adb.AdbConnection
import io.github.muntashirakon.adb.PairingConnectionCtx
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Date
import java.util.concurrent.TimeUnit
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

/** Only ever connects to the device itself, runs one fixed grant, then closes ADB. */
@RequiresApi(30)
internal object WirelessAdbTransport {
    private const val HOST = "127.0.0.1"
    private const val DEVICE_NAME = "Regions"
    private data class Identity(val keys: java.security.KeyPair, val certificate: X509Certificate)

    // The library caches its TLS context. Keep one in-memory identity for this process.
    // No private key or pairing code is persisted.
    private val identity: Identity by lazy {
        val random = SecureRandom()
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048, random) }.generateKeyPair()
        val subject = X500Name("CN=Regions Wi-Fi ADB")
        val now = System.currentTimeMillis()
        val builder = JcaX509v3CertificateBuilder(
            subject, BigInteger(128, random).setBit(127),
            Date(now - 60_000L), Date(now + 365L * 24 * 60 * 60 * 1000),
            subject, keys.public
        )
        val signer = JcaContentSignerBuilder("SHA256withRSA").build(keys.private)
        Identity(keys, JcaX509CertificateConverter().getCertificate(builder.build(signer)))
    }

    fun pair(endpoint: LocalAdbEndpoint, code: String): Boolean {
        require(endpoint.kind == AdbServiceKind.PAIRING && LocalAdbEndpoint.validCode(code))
        val bytes = code.toByteArray(Charsets.UTF_8)
        try {
            val id = identity
            PairingConnectionCtx(HOST, endpoint.port, bytes, id.keys.private, id.certificate, DEVICE_NAME).use {
                it.start()
            }
            return true
        } finally {
            bytes.fill(0)
        }
    }

    fun grant(context: Context, endpoint: LocalAdbEndpoint, active: () -> Boolean): Boolean {
        require(endpoint.kind == AdbServiceKind.CONNECT)
        if (!active()) return false
        if (hasPermission(context)) return true
        val id = identity
        AdbConnection.Builder(HOST, endpoint.port)
            .setApi(Build.VERSION.SDK_INT)
            .setPrivateKey(id.keys.private)
            .setCertificate(id.certificate)
            .setDeviceName(DEVICE_NAME)
            .build().use { connection ->
                if (!connection.connect(8, TimeUnit.SECONDS, true) || !active()) return false
                // No arbitrary command, package or permission can be supplied by an intent.
                connection.open("shell:pm grant io.github.bexonpak.regions android.permission.CHANGE_CONFIGURATION").use {
                    repeat(50) {
                        if (!active()) return false
                        if (hasPermission(context)) return true
                        Thread.sleep(100)
                    }
                    return hasPermission(context)
                }
            }
    }

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CHANGE_CONFIGURATION) ==
            PackageManager.PERMISSION_GRANTED
}
