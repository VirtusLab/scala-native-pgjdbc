/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security.cert

import java.security.{InvalidKeyException, NoSuchAlgorithmException, NoSuchProviderException, PublicKey, SignatureException}
import java.util.Arrays

/** JDK-shaped `java.security.cert.Certificate` for Scala Native (missing from javalib).
  *
  * The abstract API of the JDK class. The only implementation is the OpenSSL-backed X.509
  * certificate created by `CertificateFactory` and the TLS socket (docs/SSL.md 5.5).
  */
abstract class Certificate protected (`type`: String) extends java.io.Serializable {

  /** The type of this certificate, e.g. `X.509`. */
  final def getType(): String = `type`

  /** Two certificates are equal when their encoded forms are equal. */
  override def equals(other: Any): Boolean = other match {
    case that: AnyRef if this eq that => true
    case that: Certificate            =>
      try {
        Arrays.equals(getEncoded(), that.getEncoded())
      } catch {
        case _: CertificateException => false
      }
    case _ => false
  }

  /** A hash code computed from the encoded form. */
  override def hashCode(): Int =
    try {
      Arrays.hashCode(getEncoded())
    } catch {
      case _: CertificateException => 0
    }

  /** The encoded form of this certificate (DER for X.509). */
  @throws[CertificateEncodingException]
  def getEncoded(): Array[Byte]

  /** Verifies that this certificate was signed with the private key matching `key`. */
  @throws[CertificateException]
  @throws[NoSuchAlgorithmException]
  @throws[InvalidKeyException]
  @throws[NoSuchProviderException]
  @throws[SignatureException]
  def verify(key: PublicKey): Unit

  /** As `verify(key)`, with the signature implementation of the named provider. */
  @throws[CertificateException]
  @throws[NoSuchAlgorithmException]
  @throws[InvalidKeyException]
  @throws[NoSuchProviderException]
  @throws[SignatureException]
  def verify(key: PublicKey, sigProvider: String): Unit

  override def toString(): String

  /** The public key of this certificate. */
  def getPublicKey(): PublicKey
}
