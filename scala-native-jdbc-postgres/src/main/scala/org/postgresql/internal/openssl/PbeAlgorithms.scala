/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.internal.openssl

import java.io.IOException
import java.util.Locale

/** JDK names of the password-based encryption algorithms of encrypted PKCS#8 keys, by OID, as
  * `EncryptedPrivateKeyInfo.getAlgName` reports them (for PBES2, the JDK's
  * `PBEWith<prf>And<cipher>` name derived from the parameters). Not part of pgjdbc.
  */
object PbeAlgorithms {

  private val byOid: Map[String, String] = Map(
    "1.2.840.113549.1.5.3" -> "PBEWithMD5AndDES",
    "1.2.840.113549.1.5.6" -> "PBEWithMD5AndRC2",
    "1.2.840.113549.1.5.10" -> "PBEWithSHA1AndDES",
    "1.2.840.113549.1.5.11" -> "PBEWithSHA1AndRC2",
    "1.2.840.113549.1.12.1.1" -> "PBEWithSHA1AndRC4_128",
    "1.2.840.113549.1.12.1.2" -> "PBEWithSHA1AndRC4_40",
    "1.2.840.113549.1.12.1.3" -> "PBEWithSHA1AndDESede",
    "1.2.840.113549.1.12.1.5" -> "PBEWithSHA1AndRC2_128",
    "1.2.840.113549.1.12.1.6" -> "PBEWithSHA1AndRC2_40",
    "1.2.840.113549.1.5.13" -> "PBES2"
  )

  private val prfByOid: Map[String, String] = Map(
    "1.2.840.113549.2.7" -> "HmacSHA1",
    "1.2.840.113549.2.8" -> "HmacSHA224",
    "1.2.840.113549.2.9" -> "HmacSHA256",
    "1.2.840.113549.2.10" -> "HmacSHA384",
    "1.2.840.113549.2.11" -> "HmacSHA512",
    "1.2.840.113549.2.12" -> "HmacSHA512/224",
    "1.2.840.113549.2.13" -> "HmacSHA512/256"
  )

  private val cipherByOid: Map[String, String] = Map(
    "2.16.840.1.101.3.4.1.2" -> "AES_128",
    "2.16.840.1.101.3.4.1.22" -> "AES_192",
    "2.16.840.1.101.3.4.1.42" -> "AES_256",
    "1.2.840.113549.3.7" -> "DESede",
    "1.3.14.3.2.7" -> "DES"
  )

  private val PBKDF2 = "1.2.840.113549.1.5.12"

  /** True for the names this table produces (and PBE names in general). */
  def isPbe(name: String): Boolean = {
    val n = name.toUpperCase(Locale.ROOT)
    n.startsWith("PBEWITH") || n == "PBES2" || n == "PBE"
  }

  /** The JDK name for an `AlgorithmIdentifier` with the given OID and DER parameters. */
  def name(oid: String, params: Array[Byte]): String =
    byOid.get(oid) match {
      case Some("PBES2") if params != null =>
        try pbes2Name(params)
        catch { case _: IOException => "PBES2" }
      case Some(n) => n
      case None    => oid
    }

  /** `PBEWith<prf>And<cipher>` from `PBES2-params`, e.g. `PBEWithHmacSHA256AndAES_256`. */
  @throws[IOException]
  private def pbes2Name(params: Array[Byte]): String = {
    val seq = Der.read(params).children
    val kdf = seq.head.children
    val enc = seq(1).children
    val kdfOid = Der.oidToString(kdf.head.content)
    if (kdfOid != PBKDF2) throw new IOException("not PBKDF2")
    val kdfParams = kdf(1).children
    val prf = kdfParams.find(_.tag == Der.SEQUENCE) match {
      case Some(alg) => prfByOid.getOrElse(Der.oidToString(alg.children.head.content), "")
      case None      => "HmacSHA1"
    }
    val cipher = cipherByOid.getOrElse(Der.oidToString(enc.head.content), "")
    if (prf.isEmpty || cipher.isEmpty) throw new IOException("unknown PBES2 algorithms")
    "PBEWith" + prf + "And" + cipher
  }
}
