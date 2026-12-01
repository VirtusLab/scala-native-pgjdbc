/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.net.ssl

import java.security.{InvalidAlgorithmParameterException, KeyStore, KeyStoreException, NoSuchAlgorithmException, NoSuchProviderException, UnrecoverableKeyException}
import java.util.{Locale, Objects}

import org.postgresql.internal.openssl.{OpenSsl, OpenSslKeyManager}

/** JDK-shaped `javax.net.ssl.KeyManagerFactory` for Scala Native (missing from javalib).
  *
  * Algorithms `SunX509` (the default), `NewSunX509` and `PKIX`: an `X509KeyManager` over the key
  * store's private-key entries, all recovered with the given password when `init` runs (as SunX509
  * does). Used by pgjdbc's `DbKeyStoreSocketFactory` and the default `SSLContext`.
  */
class KeyManagerFactory private (algorithm: String) {

  private var keyManager: OpenSslKeyManager = null

  final def getAlgorithm(): String = algorithm

  final def getProvider(): String = "SunJSSE"

  @throws[KeyStoreException]
  @throws[NoSuchAlgorithmException]
  @throws[UnrecoverableKeyException]
  final def init(ks: KeyStore, password: Array[Char]): Unit =
    keyManager = OpenSslKeyManager.of(ks, password)

  @throws[InvalidAlgorithmParameterException]
  final def init(spec: ManagerFactoryParameters): Unit =
    throw new InvalidAlgorithmParameterException("Scala Native: ManagerFactoryParameters are not supported")

  final def getKeyManagers(): Array[KeyManager] = {
    if (keyManager == null) throw new IllegalStateException("KeyManagerFactoryImpl is not initialized")
    Array[KeyManager](keyManager)
  }
}

object KeyManagerFactory {
  private val known = Set("SUNX509", "NEWSUNX509", "PKIX")

  final def getDefaultAlgorithm(): String = {
    val a = System.getProperty("ssl.KeyManagerFactory.algorithm")
    if (a == null || a.isEmpty) "SunX509" else a
  }

  @throws[NoSuchAlgorithmException]
  final def getInstance(algorithm: String): KeyManagerFactory = {
    Objects.requireNonNull(algorithm, "null algorithm name")
    if (!known.contains(algorithm.toUpperCase(Locale.ROOT)))
      throw new NoSuchAlgorithmException(algorithm + " KeyManagerFactory not available")
    new KeyManagerFactory(algorithm)
  }

  @throws[NoSuchAlgorithmException]
  @throws[NoSuchProviderException]
  final def getInstance(algorithm: String, provider: String): KeyManagerFactory = {
    if (provider == null || provider.isEmpty) throw new IllegalArgumentException("missing provider")
    if (provider != "SunJSSE" && !OpenSsl.SunProviders.contains(provider))
      throw new NoSuchProviderException("no such provider: " + provider)
    getInstance(algorithm)
  }
}
