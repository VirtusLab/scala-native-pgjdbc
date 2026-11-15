/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package java.security.cert

import java.util.Arrays

/** JDK-shaped `java.security.cert.Certificate` for Scala Native (missing from
  * javalib).
  *
  * Minimal declaration so that channel binding (`TlsServerEndpoint`) and the
  * `ssl` package compile and link. It belongs to the SSL slice, which will
  * provide an implementation over OpenSSL libssl and complete the API
  * (`getPublicKey`, `verify`, which need `java.security.PublicKey`).
  */
abstract class Certificate protected (`type`: String)
    extends java.io.Serializable {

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

  override def toString(): String
}
