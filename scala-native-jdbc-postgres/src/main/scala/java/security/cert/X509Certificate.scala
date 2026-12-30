/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security.cert

import java.math.BigInteger
import java.security.{Principal, PublicKey}
import java.util.{Collection, Date, List => JList}

import javax.security.auth.x500.X500Principal

/** JDK-shaped `java.security.cert.X509Certificate` for Scala Native (missing from javalib).
  *
  * The JDK's abstract API. Its concrete members with a default in the JDK (`getSubjectX500Principal`,
  * `getSubjectAlternativeNames`, ...) parse `getEncoded()` here too, through OpenSSL, so a foreign
  * subclass gets them as on the JVM. The certificates the shims create
  * (`org.postgresql.internal.openssl.OpenSslX509Certificate`) override everything.
  */
abstract class X509Certificate protected () extends Certificate("X.509") with X509Extension {

  private def parsed: X509Certificate =
    org.postgresql.internal.openssl.OpenSslX509Certificate.fromEncoded(getEncoded())

  /** Checks that the certificate is currently valid. */
  @throws[CertificateExpiredException]
  @throws[CertificateNotYetValidException]
  def checkValidity(): Unit

  /** Checks that the certificate is valid at `date`. */
  @throws[CertificateExpiredException]
  @throws[CertificateNotYetValidException]
  def checkValidity(date: Date): Unit

  /** The version number (1, 2 or 3). */
  def getVersion(): Int

  /** The serial number. */
  def getSerialNumber(): BigInteger

  /** Deprecated in the JDK: the issuer as a `Principal`. */
  def getIssuerDN(): Principal

  /** The issuer distinguished name. */
  def getIssuerX500Principal(): X500Principal = parsed.getIssuerX500Principal()

  /** Deprecated in the JDK: the subject as a `Principal`. */
  def getSubjectDN(): Principal

  /** The subject distinguished name. */
  def getSubjectX500Principal(): X500Principal = parsed.getSubjectX500Principal()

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

  /** The issuerUniqueID bits, or null. */
  def getIssuerUniqueID(): Array[Boolean]

  /** The subjectUniqueID bits, or null. */
  def getSubjectUniqueID(): Array[Boolean]

  /** The key usage bits, or null when the extension is absent. */
  def getKeyUsage(): Array[Boolean]

  /** The extended key usage OIDs, or null when the extension is absent. */
  @throws[CertificateParsingException]
  def getExtendedKeyUsage(): JList[String] = parsed.getExtendedKeyUsage()

  /** The path length constraint for a CA, `Integer.MAX_VALUE` without limit, -1 for a non-CA. */
  def getBasicConstraints(): Int

  /** The subjectAltName entries as (type, value) lists, or null when the extension is absent. */
  @throws[CertificateParsingException]
  def getSubjectAlternativeNames(): Collection[JList[_]] = parsed.getSubjectAlternativeNames()

  /** The issuerAltName entries as (type, value) lists, or null when the extension is absent. */
  @throws[CertificateParsingException]
  def getIssuerAlternativeNames(): Collection[JList[_]] = parsed.getIssuerAlternativeNames()
}
