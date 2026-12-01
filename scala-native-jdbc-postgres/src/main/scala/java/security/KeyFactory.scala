/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security

import java.security.spec.{InvalidKeySpecException, KeySpec, PKCS8EncodedKeySpec, X509EncodedKeySpec}
import java.util.{Locale, Objects}

import org.postgresql.internal.openssl.{KeySupport, OpenSsl, OpenSslPrivateKey, OpenSslPublicKey}

/** JDK-shaped `java.security.KeyFactory` for Scala Native (missing from javalib), backed by OpenSSL
  * libcrypto.
  *
  * Algorithms: `RSA`, `RSASSA-PSS`, `EC`, `DSA`, `EdDSA` (`Ed25519`, `Ed448`), `XDH` (`X25519`,
  * `X448`), `DH`. Converts PKCS#8 and X.509 encoded key specs. As in the JDK, a key of another type
  * than the factory's algorithm is rejected with `InvalidKeySpecException` (pgjdbc's
  * `LazyKeyManager` relies on that to detect an encrypted key).
  */
class KeyFactory private (algorithm: String) {

  /** The algorithm name, as given to `getInstance`. */
  final def getAlgorithm(): String = algorithm

  /** The provider name the shims report (`SunRsaSign`, `SunEC`, ... are all OpenSSL here). */
  final def getProvider(): String = "SUN"

  @throws[InvalidKeySpecException]
  final def generatePrivate(keySpec: KeySpec): PrivateKey = keySpec match {
    case ks: PKCS8EncodedKeySpec => KeySupport.privateKey(ks.getEncoded(), algorithm)
    case null                    => throw new InvalidKeySpecException("key spec is null")
    case _ =>
      throw new InvalidKeySpecException(
        "Only PKCS8EncodedKeySpec supported for " + algorithm + " private keys"
      )
  }

  @throws[InvalidKeySpecException]
  final def generatePublic(keySpec: KeySpec): PublicKey = keySpec match {
    case ks: X509EncodedKeySpec => KeySupport.publicKey(ks.getEncoded(), algorithm)
    case null                   => throw new InvalidKeySpecException("key spec is null")
    case _ =>
      throw new InvalidKeySpecException(
        "Only X509EncodedKeySpec supported for " + algorithm + " public keys"
      )
  }

  @throws[InvalidKeySpecException]
  final def getKeySpec[T <: KeySpec](key: Key, keySpec: Class[T]): T = {
    if (key == null || keySpec == null) throw new InvalidKeySpecException("null argument")
    if (keySpec.isAssignableFrom(classOf[PKCS8EncodedKeySpec]) && key.isInstanceOf[PrivateKey])
      new PKCS8EncodedKeySpec(key.getEncoded()).asInstanceOf[T]
    else if (keySpec.isAssignableFrom(classOf[X509EncodedKeySpec]) && key.isInstanceOf[PublicKey])
      new X509EncodedKeySpec(key.getEncoded()).asInstanceOf[T]
    else throw new InvalidKeySpecException("Unsupported key spec " + keySpec.getName)
  }

  @throws[InvalidKeyException]
  final def translateKey(key: Key): Key = key match {
    case k: OpenSslPrivateKey => k
    case k: OpenSslPublicKey  => k
    case k: PrivateKey =>
      try generatePrivate(new PKCS8EncodedKeySpec(k.getEncoded()))
      catch { case e: InvalidKeySpecException => throw new InvalidKeyException(e) }
    case k: PublicKey =>
      try generatePublic(new X509EncodedKeySpec(k.getEncoded()))
      catch { case e: InvalidKeySpecException => throw new InvalidKeyException(e) }
    case _ => throw new InvalidKeyException("Unsupported key " + key)
  }
}

object KeyFactory {
  private val algorithms =
    Set("RSA", "RSASSA-PSS", "EC", "DSA", "EDDSA", "ED25519", "ED448", "XDH", "X25519", "X448", "DH",
      "DIFFIEHELLMAN")

  @throws[NoSuchAlgorithmException]
  def getInstance(algorithm: String): KeyFactory = {
    Objects.requireNonNull(algorithm, "null algorithm name")
    if (!algorithms.contains(algorithm.toUpperCase(Locale.ROOT)))
      throw new NoSuchAlgorithmException(algorithm + " KeyFactory not available")
    new KeyFactory(algorithm)
  }

  @throws[NoSuchAlgorithmException]
  @throws[NoSuchProviderException]
  def getInstance(algorithm: String, provider: String): KeyFactory = {
    if (provider == null || provider.isEmpty) throw new IllegalArgumentException("missing provider")
    if (!OpenSsl.SunProviders.contains(provider) && provider != "SunRsaSign" && provider != "SunEC")
      throw new NoSuchProviderException("no such provider: " + provider)
    getInstance(algorithm)
  }
}
