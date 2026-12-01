/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.net.ssl

import java.security.{KeyManagementException, KeyStore, NoSuchAlgorithmException, NoSuchProviderException, SecureRandom}
import java.util.{Locale, Objects}

import org.postgresql.internal.openssl.{OpenSsl, OpenSslContextConfig, OpenSslSocketFactory}

/** JDK-shaped `javax.net.ssl.SSLContext` for Scala Native (missing from javalib), backed by
  * OpenSSL libssl (docs/SSL.md 5).
  *
  * Client side only. As in JSSE, `init` takes the first `X509KeyManager` and the first
  * `X509TrustManager` of the arrays; null trust managers mean the default
  * `TrustManagerFactory`'s, null key managers mean no client certificate. Protocols: `TLS`, `SSL`,
  * `TLSv1.3` (TLS 1.3 and 1.2 enabled), `TLSv1.2`, `TLSv1.1`, `TLSv1` (that version only), and
  * `Default`. There is no `SSLEngine`.
  */
class SSLContext private (protocol: String, private var config: OpenSslContextConfig) {

  final def getProtocol(): String = protocol

  final def getProvider(): String = "SunJSSE"

  @throws[KeyManagementException]
  final def init(km: Array[KeyManager], tm: Array[TrustManager], random: SecureRandom): Unit = {
    if (protocol == "Default")
      throw new KeyManagementException("Default SSLContext is initialized automatically")
    val keyManager: X509KeyManager =
      if (km == null) null else km.collectFirst { case k: X509KeyManager => k }.orNull
    val trustManager: X509TrustManager =
      if (tm == null) SSLContext.defaultTrustManager()
      else
        tm.collectFirst { case t: X509TrustManager => t }
          .getOrElse(throw new KeyManagementException("No X509TrustManager implementation available"))
    config = new OpenSslContextConfig(keyManager, trustManager, SSLContext.protocolsFor(protocol))
  }

  private def initialized: OpenSslContextConfig = {
    if (config == null) throw new IllegalStateException("SSLContext is not initialized")
    config
  }

  final def getSocketFactory(): SSLSocketFactory = new OpenSslSocketFactory(initialized)

  final def getDefaultSSLParameters(): SSLParameters = {
    val c = initialized
    new SSLParameters(c.defaultCipherSuites(), c.protocols.clone())
  }

  final def getSupportedSSLParameters(): SSLParameters = {
    val c = initialized
    new SSLParameters(c.supportedCipherSuites(), OpenSslContextConfig.SupportedProtocols.clone())
  }
}

object SSLContext {
  private var defaultContext: SSLContext = null

  private val known = Set("TLS", "SSL", "TLSV1.3", "TLSV1.2", "TLSV1.1", "TLSV1", "SSLV3", "DEFAULT")

  private def protocolsFor(protocol: String): Array[String] =
    protocol.toUpperCase(Locale.ROOT) match {
      case "TLSV1.2" => Array("TLSv1.2")
      case "TLSV1.1" => Array("TLSv1.1")
      case "TLSV1"   => Array("TLSv1")
      case _         => Array("TLSv1.3", "TLSv1.2")
    }

  private def defaultTrustManager(): X509TrustManager = {
    val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    tmf.init(null: KeyStore)
    tmf.getTrustManagers().collectFirst { case t: X509TrustManager => t }.orNull
  }

  @throws[NoSuchAlgorithmException]
  def getInstance(protocol: String): SSLContext = {
    Objects.requireNonNull(protocol, "null protocol name")
    if (!known.contains(protocol.toUpperCase(Locale.ROOT)))
      throw new NoSuchAlgorithmException(protocol + " SSLContext not available")
    if (protocol.equalsIgnoreCase("Default")) getDefault()
    else new SSLContext(protocol, null)
  }

  @throws[NoSuchAlgorithmException]
  @throws[NoSuchProviderException]
  def getInstance(protocol: String, provider: String): SSLContext = {
    if (provider == null || provider.isEmpty) throw new IllegalArgumentException("missing provider")
    if (provider != "SunJSSE" && !OpenSsl.SunProviders.contains(provider))
      throw new NoSuchProviderException("no such provider: " + provider)
    getInstance(protocol)
  }

  /** The default context: key managers from `javax.net.ssl.keyStore` (+ `keyStoreType`,
    * `keyStorePassword`) if set, trust managers from the default `TrustManagerFactory`.
    */
  @throws[NoSuchAlgorithmException]
  def getDefault(): SSLContext = synchronized {
    if (defaultContext == null) {
      try {
        val keyManager: X509KeyManager = {
          val path = System.getProperty("javax.net.ssl.keyStore")
          if (path == null || path.isEmpty || path == "NONE") null
          else {
            val tpe = Option(System.getProperty("javax.net.ssl.keyStoreType")).getOrElse(KeyStore.getDefaultType())
            val pwd = Option(System.getProperty("javax.net.ssl.keyStorePassword")).map(_.toCharArray).orNull
            val ks = KeyStore.getInstance(tpe)
            val in = new java.io.FileInputStream(path)
            try ks.load(in, pwd)
            finally in.close()
            val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            kmf.init(ks, pwd)
            kmf.getKeyManagers().collectFirst { case k: X509KeyManager => k }.orNull
          }
        }
        defaultContext = new SSLContext(
          "Default",
          new OpenSslContextConfig(keyManager, defaultTrustManager(), protocolsFor("TLS"))
        )
      } catch {
        case e: NoSuchAlgorithmException => throw e
        case e: Exception =>
          throw new NoSuchAlgorithmException("Error constructing implementation (algorithm: Default, provider: SunJSSE, class: sun.security.ssl.SSLContextImpl$DefaultSSLContext)", e)
      }
    }
    defaultContext
  }

  def setDefault(context: SSLContext): Unit = synchronized {
    if (context == null) throw new NullPointerException()
    defaultContext = context
  }
}
