/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.crypto

import java.security.{AlgorithmParameters, InvalidAlgorithmParameterException, InvalidKeyException, Key, NoSuchAlgorithmException, SecureRandom}
import java.security.spec.AlgorithmParameterSpec
import java.util.Objects

import javax.crypto.interfaces.PBEKey
import javax.crypto.spec.PBEKeySpec

import org.postgresql.internal.openssl.PbeAlgorithms

/** JDK-shaped `javax.crypto.Cipher` for Scala Native (missing from javalib).
  *
  * Scala Native: only the PBE algorithms of encrypted PKCS#8 keys, and only as a carrier: `init`
  * keeps the PBE key's password, which `EncryptedPrivateKeyInfo.getKeySpec(cipher)` uses to decrypt
  * the key with OpenSSL. This is exactly the sequence pgjdbc's `LazyKeyManager` runs. `update` and
  * `doFinal` are not supported; this is not a general cipher.
  */
class Cipher private (transformation: String) {

  private var mode = 0
  private var password: Array[Char] = null

  final def getAlgorithm(): String = transformation

  @throws[InvalidKeyException]
  final def init(opmode: Int, key: Key): Unit = {
    checkMode(opmode)
    mode = opmode
    password = Cipher.passwordOf(key)
  }

  @throws[InvalidKeyException]
  final def init(opmode: Int, key: Key, random: SecureRandom): Unit = init(opmode, key)

  @throws[InvalidKeyException]
  @throws[InvalidAlgorithmParameterException]
  final def init(opmode: Int, key: Key, params: AlgorithmParameters): Unit = init(opmode, key)

  @throws[InvalidKeyException]
  @throws[InvalidAlgorithmParameterException]
  final def init(opmode: Int, key: Key, params: AlgorithmParameters, random: SecureRandom): Unit =
    init(opmode, key)

  @throws[InvalidKeyException]
  @throws[InvalidAlgorithmParameterException]
  final def init(opmode: Int, key: Key, params: AlgorithmParameterSpec): Unit = init(opmode, key)

  @throws[IllegalBlockSizeException]
  @throws[BadPaddingException]
  final def doFinal(input: Array[Byte]): Array[Byte] =
    throw new IllegalStateException(
      "Scala Native: Cipher " + transformation + " only decrypts EncryptedPrivateKeyInfo"
    )

  private def checkMode(opmode: Int): Unit =
    if (opmode < Cipher.ENCRYPT_MODE || opmode > Cipher.UNWRAP_MODE)
      throw new java.security.InvalidParameterException("Invalid operation mode")

  /** The password of the decryption key, or null when not initialized for decryption. */
  private[crypto] def pbePassword(): Array[Char] =
    if (mode == Cipher.DECRYPT_MODE || mode == Cipher.UNWRAP_MODE) password else null
}

object Cipher {
  final val ENCRYPT_MODE = 1
  final val DECRYPT_MODE = 2
  final val WRAP_MODE = 3
  final val UNWRAP_MODE = 4
  final val PUBLIC_KEY = 1
  final val PRIVATE_KEY = 2
  final val SECRET_KEY = 3

  @throws[NoSuchAlgorithmException]
  @throws[NoSuchPaddingException]
  final def getInstance(transformation: String): Cipher = {
    Objects.requireNonNull(transformation, "null transformation")
    if (!PbeAlgorithms.isPbe(transformation.split("/")(0)))
      throw new NoSuchAlgorithmException("Cannot find any provider supporting " + transformation)
    new Cipher(transformation)
  }

  /** The password a PBE key carries. */
  @throws[InvalidKeyException]
  private[crypto] def passwordOf(key: Key): Array[Char] = key match {
    case k: PBEKey                          => k.getPassword()
    case k: SecretKeyFactory.PBEPasswordKey => k.getPassword()
    case k: Key if k != null && "RAW".equalsIgnoreCase(k.getFormat()) =>
      new String(k.getEncoded(), java.nio.charset.StandardCharsets.UTF_8).toCharArray
    case _ => throw new InvalidKeyException("Missing password")
  }
}
