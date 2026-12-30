/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.net.ssl

import java.security.{InvalidAlgorithmParameterException, KeyStore, KeyStoreException, NoSuchAlgorithmException, NoSuchProviderException}
import java.security.cert.X509Certificate
import java.util.{Locale, Objects}

import org.postgresql.internal.openssl.{OpenSsl, OpenSslTrustManager, OpenSslX509Certificate}

/** JDK-shaped `javax.net.ssl.TrustManagerFactory` for Scala Native (missing from javalib).
  *
  * Algorithms `PKIX` (the default; aliases `SunPKIX`, `X509`, `X.509`) and `SunX509`, both giving
  * an OpenSSL `X509_verify_cert` trust manager over the key store's trusted certificates
  * (docs/SSL.md 5.5). `init(null)` uses `javax.net.ssl.trustStore` (+ `trustStoreType`,
  * `trustStorePassword`) when set, otherwise OpenSSL's default CA paths (which honour
  * `SSL_CERT_FILE` and `SSL_CERT_DIR`) in place of the JDK's `cacerts` (docs/SSL.md 5.6).
  */
class TrustManagerFactory private (algorithm: String) {

  private var trustManager: OpenSslTrustManager = null

  final def getAlgorithm(): String = algorithm

  final def getProvider(): String = "SunJSSE"

  @throws[KeyStoreException]
  final def init(ks: KeyStore): Unit = {
    val store =
      if (ks != null) ks
      else {
        val path = System.getProperty("javax.net.ssl.trustStore")
        if (path == null || path.isEmpty || path == "NONE") null
        else {
          val tpe = Option(System.getProperty("javax.net.ssl.trustStoreType")).getOrElse(KeyStore.getDefaultType())
          val pwd = Option(System.getProperty("javax.net.ssl.trustStorePassword")).map(_.toCharArray).orNull
          val s = KeyStore.getInstance(tpe)
          try {
            val in = new java.io.FileInputStream(path)
            try s.load(in, pwd)
            finally in.close()
          } catch {
            case e: KeyStoreException => throw e
            case e: Exception         => throw new KeyStoreException("problem accessing trust store", e)
          }
          s
        }
      }
    trustManager =
      if (store == null) OpenSslTrustManager.system()
      else {
        // the JDK trusts the trusted certificate entries and the end-entity certificates of key entries
        val anchors = List.newBuilder[OpenSslX509Certificate]
        val aliases = store.aliases()
        while (aliases.hasMoreElements()) {
          val alias = aliases.nextElement()
          val c = store.getCertificate(alias)
          c match {
            case x: X509Certificate => anchors += OpenSslX509Certificate.of(x)
            case _                  =>
          }
        }
        OpenSslTrustManager.of(anchors.result())
      }
  }

  @throws[InvalidAlgorithmParameterException]
  final def init(spec: ManagerFactoryParameters): Unit =
    throw new InvalidAlgorithmParameterException("Scala Native: ManagerFactoryParameters are not supported")

  final def getTrustManagers(): Array[TrustManager] = {
    if (trustManager == null) throw new IllegalStateException("TrustManagerFactoryImpl is not initialized")
    Array[TrustManager](trustManager)
  }
}

object TrustManagerFactory {
  private val known = Set("PKIX", "SUNPKIX", "X509", "X.509", "SUNX509")

  final def getDefaultAlgorithm(): String = {
    val a = System.getProperty("ssl.TrustManagerFactory.algorithm")
    if (a == null || a.isEmpty) "PKIX" else a
  }

  @throws[NoSuchAlgorithmException]
  final def getInstance(algorithm: String): TrustManagerFactory = {
    Objects.requireNonNull(algorithm, "null algorithm name")
    if (!known.contains(algorithm.toUpperCase(Locale.ROOT)))
      throw new NoSuchAlgorithmException(algorithm + " TrustManagerFactory not available")
    new TrustManagerFactory(algorithm)
  }

  @throws[NoSuchAlgorithmException]
  @throws[NoSuchProviderException]
  final def getInstance(algorithm: String, provider: String): TrustManagerFactory = {
    if (provider == null || provider.isEmpty) throw new IllegalArgumentException("missing provider")
    if (provider != "SunJSSE" && !OpenSsl.SunProviders.contains(provider))
      throw new NoSuchProviderException("no such provider: " + provider)
    getInstance(algorithm)
  }
}
