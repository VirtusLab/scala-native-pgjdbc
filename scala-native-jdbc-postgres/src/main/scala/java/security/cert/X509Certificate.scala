/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package java.security.cert

import java.math.BigInteger
import java.util.Date

/** JDK-shaped `java.security.cert.X509Certificate` for Scala Native (missing
  * from javalib).
  *
  * Minimal declaration so that channel binding (`TlsServerEndpoint` uses
  * `getSigAlgName` and `getEncoded`) and the `ssl` package compile and link. It
  * belongs to the SSL slice, which will provide an implementation over OpenSSL
  * libssl and complete the API (validity checks, principals, key usage, ...),
  * each of which needs further missing JDK types.
  */
abstract class X509Certificate protected () extends Certificate("X.509") {

  /** The version number (1, 2 or 3). */
  def getVersion(): Int

  /** The serial number. */
  def getSerialNumber(): BigInteger

  /** The start of the validity period. */
  def getNotBefore(): Date

  /** The end of the validity period. */
  def getNotAfter(): Date

  /** The DER-encoded `tbsCertificate`. */
  @throws[CertificateEncodingException]
  def getTBSCertificate(): Array[Byte]

  /** The signature value bits. */
  def getSignature(): Array[Byte]

  /** The signature algorithm name, e.g. `SHA256withRSA`. */
  def getSigAlgName(): String

  /** The signature algorithm OID string. */
  def getSigAlgOID(): String

  /** The DER-encoded signature algorithm parameters, or null. */
  def getSigAlgParams(): Array[Byte]
}
