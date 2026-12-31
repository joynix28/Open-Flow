package com.botillon.flowscribe.link

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.conscrypt.Conscrypt
import java.io.File
import java.math.BigInteger
import java.net.NetworkInterface
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Security
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * Notre propre « Shizuku » : l'application se relie au débogage sans fil de son propre téléphone.
 * Elle ne parle qu'à 127.0.0.1, le temps de poser les autorisations demandées, puis raccroche.
 */
class OwnAdb private constructor(ctx: Context) : AbsAdbConnectionManager() {
    private val dir = File(ctx.noBackupFilesDir, "adb").apply { mkdirs() }
    private val keyFile = File(dir, "key")
    private val certFile = File(dir, "cert")
    private val key: PrivateKey
    private val cert: Certificate

    init {
        if (Security.getProvider("Conscrypt") == null) runCatching { Security.insertProviderAt(Conscrypt.newProvider(), 1) }
        setApi(Build.VERSION.SDK_INT)
        setTimeout(15, TimeUnit.SECONDS)
        if (!keyFile.exists() || !certFile.exists()) create()
        key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
        cert = certFile.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
    }

    private fun create() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val name = X500Name("CN=Open Flow")
        val now = System.currentTimeMillis()
        val builder = JcaX509v3CertificateBuilder(name, BigInteger.valueOf(now), Date(now - 86_400_000L), Date(now + 20L * 365 * 86_400_000L), name, pair.public)
        val provider = BouncyCastleProvider()
        val signer = JcaContentSignerBuilder("SHA256withRSA").setProvider(provider).build(pair.private)
        certFile.writeBytes(JcaX509CertificateConverter().setProvider(provider).getCertificate(builder.build(signer)).encoded)
        keyFile.writeBytes(pair.private.encoded)
    }

    override fun getPrivateKey(): PrivateKey = key
    override fun getCertificate(): Certificate = cert
    override fun getDeviceName(): String = "Open Flow"

    fun shell(command: String): String {
        val stream = openStream("shell:$command")
        return try { stream.openInputStream().bufferedReader().use { it.readText() }.trim() } catch (e: java.io.IOException) { if (stream.isClosed) "" else throw e } finally { runCatching { stream.close() } }
    }

    companion object {
        const val PAIRING = "_adb-tls-pairing._tcp"
        const val CONNECT = "_adb-tls-connect._tcp"
        const val HOST = "127.0.0.1"
        @Volatile private var one: OwnAdb? = null
        fun get(ctx: Context): OwnAdb = one ?: synchronized(this) { one ?: OwnAdb(ctx.applicationContext).also { one = it } }

        /** Le port change à chaque activation : le téléphone l'annonce sur le réseau local. */
        suspend fun port(ctx: Context, service: String, ms: Long): Int? {
            val nsd = ctx.getSystemService(NsdManager::class.java) ?: return null
            val lock = runCatching { ctx.applicationContext.getSystemService(WifiManager::class.java).createMulticastLock("openflow").apply { setReferenceCounted(false); acquire() } }.getOrNull()
            val found = CompletableDeferred<Int?>()
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(t: String) = Unit
                override fun onDiscoveryStopped(t: String) = Unit
                override fun onServiceLost(s: NsdServiceInfo) = Unit
                override fun onStopDiscoveryFailed(t: String, c: Int) = Unit
                override fun onStartDiscoveryFailed(t: String, c: Int) { found.complete(null) }
                @Suppress("DEPRECATION")
                override fun onServiceFound(s: NsdServiceInfo) {
                    runCatching {
                        nsd.resolveService(s, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(s: NsdServiceInfo, c: Int) = Unit
                            // Un autre téléphone du même Wi-Fi s'annonce de la même façon : seule notre adresse compte.
                            override fun onServiceResolved(s: NsdServiceInfo) { if (runCatching { NetworkInterface.getByInetAddress(s.host) != null }.getOrDefault(false)) found.complete(s.port) }
                        })
                    }
                }
            }
            return try {
                nsd.discoverServices(service, NsdManager.PROTOCOL_DNS_SD, listener)
                withTimeoutOrNull(ms) { found.await() }
            } catch (_: IllegalArgumentException) { null } finally {
                runCatching { nsd.stopServiceDiscovery(listener) }
                runCatching { lock?.release() }
            }
        }
    }
}
