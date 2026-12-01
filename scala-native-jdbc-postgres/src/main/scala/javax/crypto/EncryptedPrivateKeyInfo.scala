/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.crypto

import java.io.IOException
import java.security.{AlgorithmParameters, InvalidKeyException, Key, NoSuchAlgorithmException, NoSuchProviderException}
import java.security.spec.{InvalidKeySpecException, PKCS8EncodedKeySpec}

import org.postgresql.internal.openssl.{Der, KeySupport, PbeAlgorithms}

/** JDK-shaped `javax.crypto.EncryptedPrivateKeyInfo` for Scala Native (missing from javalib): a
  * PKCS#8 `EncryptedPrivateKeyInfo`.
  *
  * `getAlgName` gives the JDK's names (`PBEWithMD5AndDES`, `PBEWithHmacSHA256AndAES_256`, ...).
  * Scala Native: decryption (`getKeySpec`) runs OpenSSL's `PKCS8_decrypt` over the whole
  * structure with the password from the PBE key or `Cipher`; PKCS#5 v1.5 algorithms load OpenSSL's
  * `legacy` provider on first use. A wrong password gives `InvalidKeySpecException`, as in the JDK.
  */
class EncryptedPrivateKeyInfo(encoded: Array[Byte]) {

  if (encoded == null) throw new NullPointerException("the encoded parameter must be non-null")

  private val der: Array[Byte] = encoded.clone()
  private val (algOid, algParams, data) =
    try {
      val seq = Der.read(der)
      if (seq.tag != Der.SEQUENCE || seq.next != der.length) throw new IOException("overrun")
      val parts = seq.children
      if (parts.size != 2 || parts(1).tag != Der.OCTET_STRING) throw new IOException("bad structure")
      val alg = parts.head.children
      val oid = Der.oidToString(alg.head.content)
      val params = if (alg.size > 1 && alg(1).tag != Der.NULL) alg(1).encoded else null
      (oid, params, parts(1).content)
    } catch {
      case e: IOException => throw e
      case e: Exception   => throw new IOException("Invalid EncryptedPrivateKeyInfo encoding", e)
    }

  if (data.isEmpty) throw new IOException("the encrypted data cannot be empty")

  /** The encryption algorithm's JDK name. */
  def getAlgName(): String = PbeAlgorithms.name(algOid, algParams)

  /** The encryption algorithm's parameters, or null. */
  def getAlgParameters(): AlgorithmParameters =
    if (algParams == null) null
    else {
      val p = AlgorithmParameters.getInstance(if (algOid == "1.2.840.113549.1.5.13") "PBES2" else getAlgName())
      p.init(algParams)
      p
    }

  /** The encrypted data. */
  def getEncryptedData(): Array[Byte] = data.clone()

  /** The ASN.1 encoding. */
  @throws[IOException]
  def getEncoded(): Array[Byte] = der.clone()

  /** Decrypts with a `Cipher` initialized for decryption with a PBE key. */
  @throws[InvalidKeySpecException]
  def getKeySpec(cipher: Cipher): PKCS8EncodedKeySpec = {
    if (cipher == null) throw new NullPointerException("cipher is null")
    val password = cipher.pbePassword()
    if (password == null) throw new InvalidKeySpecException("Cipher is not initialized for decryption")
    new PKCS8EncodedKeySpec(KeySupport.decryptPkcs8(der, password))
  }

  /** Decrypts with a PBE key. */
  @throws[NoSuchAlgorithmException]
  @throws[InvalidKeyException]
  def getKeySpec(decryptKey: Key): PKCS8EncodedKeySpec = {
    val password = Cipher.passwordOf(decryptKey)
    try new PKCS8EncodedKeySpec(KeySupport.decryptPkcs8(der, password))
    catch { case e: InvalidKeySpecException => throw new InvalidKeyException(e.getMessage, e) }
  }

  @throws[NoSuchProviderException]
  @throws[NoSuchAlgorithmException]
  @throws[InvalidKeyException]
  def getKeySpec(decryptKey: Key, providerName: String): PKCS8EncodedKeySpec = getKeySpec(decryptKey)
}
