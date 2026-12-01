package com.example.data.remote

import okhttp3.ConnectionPool
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import java.net.Proxy
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Hardens outbound TLS transport against HTTP proxy / MITM packet capture tools
 * (e.g., HttpCanary, Charles, mitmproxy, Fiddler).
 */
object NetworkSecurityGuard {

    /**
     * Checks for local loopback MITM proxy configuration before transmitting sensitive requests.
     */
    fun isLocalProxyCaptureActive(): Boolean {
        val httpProxyHost = System.getProperty("http.proxyHost")?.trim().orEmpty()
        val httpsProxyHost = System.getProperty("https.proxyHost")?.trim().orEmpty()
        return isLoopbackProxy(httpProxyHost) || isLoopbackProxy(httpsProxyHost)
    }

    private fun isLoopbackProxy(host: String): Boolean {
        if (host.isEmpty()) return false
        return host == "127.0.0.1" || host.equals("localhost", ignoreCase = true) || host == "::1"
    }

    /**
     * Builds an OkHttpClient that:
     * - Bypasses device/user HTTP proxies via Proxy.NO_PROXY
     * - Enforces TLS 1.2 / 1.3 via ConnectionSpec.RESTRICTED_TLS & MODERN_TLS
     * - Disables redirects and disk caching
     * - Rejects any certificate chain anchored by a user-installed CA certificate
     */
    fun createHardenedClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .followSslRedirects(false)
            .cache(null)
            .connectionSpecs(listOf(ConnectionSpec.RESTRICTED_TLS, ConnectionSpec.MODERN_TLS))

        val systemTrustManager = createSystemOnlyTrustManager()
        if (systemTrustManager != null) {
            try {
                val sslContext = SSLContext.getInstance("TLS")
                sslContext.init(null, arrayOf(systemTrustManager), null)
                builder.sslSocketFactory(sslContext.socketFactory, systemTrustManager)
            } catch (_: Throwable) {
                // Fall back to OS network_security_config system-only trust anchors
            }
        }

        return builder.build()
    }

    private fun createSystemOnlyTrustManager(): X509TrustManager? {
        return try {
            val systemKeyStore = KeyStore.getInstance("AndroidCAStore").apply {
                load(null, null)
            }
            // Strip any user-installed CA certificates from the in-memory trust store
            val filteredStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null, null)
                val aliases = systemKeyStore.aliases()
                while (aliases.hasMoreElements()) {
                    val alias = aliases.nextElement()
                    if (alias.startsWith("system:")) {
                        val cert = systemKeyStore.getCertificate(alias)
                        if (cert != null) {
                            setCertificateEntry(alias, cert)
                        }
                    }
                }
            }

            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(filteredStore)
            }
            val baseTm = tmf.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
                ?: return null

            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    baseTm.checkClientTrusted(chain, authType)
                }

                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    if (chain.isNullOrEmpty()) {
                        throw CertificateException("Untrusted empty certificate chain")
                    }
                    baseTm.checkServerTrusted(chain, authType)
                }

                override fun getAcceptedIssuers(): Array<X509Certificate> = baseTm.acceptedIssuers
            }
        } catch (_: Throwable) {
            // Non-Android JVM test environments do not have AndroidCAStore; rely on default TrustManager
            null
        }
    }
}
