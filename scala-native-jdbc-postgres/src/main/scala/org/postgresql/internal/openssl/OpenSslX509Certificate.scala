/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.internal.openssl

import java.math.BigInteger
import java.security.{InvalidKeyException, NoSuchProviderException, Principal, PublicKey, SignatureException}
import java.security.cert.{CertificateEncodingException, CertificateException, CertificateExpiredException, CertificateNotYetValidException, X509Certificate}
import java.util.{Collection, Date, List => JList}

import javax.security.auth.x500.X500Principal

import scala.scalanative.unsafe._

/** The `X509Certificate` the shims create (`CertificateFactory`, `KeyStore`, the TLS session). Not
  * part of pgjdbc.
  *
  * Everything is read from the DER once, at construction ([[X509Support.parseCertificate]]); no
  * native handle is kept. Names, OIDs and value formats are the JDK's (docs/SSL.md 5.5).
  */
final class OpenSslX509Certificate private (info: X509Support.CertInfo) extends X509Certificate {

  private lazy val subject = new X500Principal(info.subject)
  private lazy val issuer = new X500Principal(info.issuer)

  override def getEncoded(): Array[Byte] = info.encoded.clone()

  override def checkValidity(): Unit = checkValidity(new Date())

  override def checkValidity(date: Date): Unit = {
    val t = date.getTime
    if (t > info.notAfter)
      throw new CertificateExpiredException("NotAfter: " + new Date(info.notAfter))
    if (t < info.notBefore)
      throw new CertificateNotYetValidException("NotBefore: " + new Date(info.notBefore))
  }

  override def getVersion(): Int = info.version

  override def getSerialNumber(): BigInteger = info.serial

  override def getIssuerDN(): Principal = issuer

  override def getIssuerX500Principal(): X500Principal = issuer

  override def getSubjectDN(): Principal = subject

  override def getSubjectX500Principal(): X500Principal = subject

  override def getNotBefore(): Date = new Date(info.notBefore)

  override def getNotAfter(): Date = new Date(info.notAfter)

  @throws[CertificateEncodingException]
  override def getTBSCertificate(): Array[Byte] = info.tbs.clone()

  override def getSignature(): Array[Byte] = info.signature.clone()

  override def getSigAlgName(): String = X509Support.sigAlgNames.getOrElse(info.sigAlgOid, info.sigAlgOid)

  override def getSigAlgOID(): String = info.sigAlgOid

  override def getSigAlgParams(): Array[Byte] =
    if (info.sigAlgParams == null) null else info.sigAlgParams.clone()

  override def getIssuerUniqueID(): Array[Boolean] =
    if (info.issuerUniqueId == null) null else info.issuerUniqueId.clone()

  override def getSubjectUniqueID(): Array[Boolean] =
    if (info.subjectUniqueId == null) null else info.subjectUniqueId.clone()

  override def getKeyUsage(): Array[Boolean] =
    if (info.keyUsage == null) null else info.keyUsage.clone()

  override def getExtendedKeyUsage(): JList[String] = info.extendedKeyUsage

  override def getBasicConstraints(): Int = info.basicConstraints

  override def getSubjectAlternativeNames(): Collection[JList[_]] =
    info.subjectAltNames.asInstanceOf[Collection[JList[_]]]

  override def getIssuerAlternativeNames(): Collection[JList[_]] =
    info.issuerAltNames.asInstanceOf[Collection[JList[_]]]

  override def hasUnsupportedCriticalExtension(): Boolean = info.unsupportedCritical

  override def getCriticalExtensionOIDs(): java.util.Set[String] = info.criticalOids

  override def getNonCriticalExtensionOIDs(): java.util.Set[String] = info.nonCriticalOids

  override def getExtensionValue(oid: String): Array[Byte] = {
    val v = info.extensionValues.get(oid)
    if (v == null) null else v.clone()
  }

  override def getPublicKey(): PublicKey =
    new OpenSslPublicKey(info.publicKeyAlgorithm, info.publicKey)

  override def verify(key: PublicKey): Unit = {
    val x = X509Support.x509FromDer(info.encoded)
    try {
      KeySupport.withPublicKey(key) { pkey =>
        val r = LibX509.X509_verify(x, pkey)
        if (r != 1) {
          val e = X509Support.errorsOr("signature does not match")
          throw new SignatureException("Signature does not match: " + e)
        }
      }
    } finally {
      LibX509.X509_free(x)
      LibX509.ERR_clear_error()
    }
  }

  override def verify(key: PublicKey, sigProvider: String): Unit = {
    if (sigProvider != null && !OpenSsl.SunProviders.contains(sigProvider))
      throw new NoSuchProviderException("no such provider: " + sigProvider)
    verify(key)
  }

  override def toString(): String = {
    val sb = new java.lang.StringBuilder
    sb.append("[\n[\n")
    sb.append("  Version: V").append(info.version).append('\n')
    sb.append("  Subject: ").append(subject.toString).append('\n')
    sb.append("  Signature Algorithm: ").append(getSigAlgName()).append(", OID = ")
      .append(info.sigAlgOid).append("\n\n")
    sb.append("  Key:  ").append(info.publicKeyAlgorithm).append(" public key\n")
    sb.append("  Validity: [From: ").append(new Date(info.notBefore)).append(",\n")
    sb.append("               To: ").append(new Date(info.notAfter)).append("]\n")
    sb.append("  Issuer: ").append(issuer.toString).append('\n')
    sb.append("  SerialNumber: [    ").append(info.serial.toString(16)).append("]\n")
    sb.append("]\n]")
    sb.toString
  }
}

object OpenSslX509Certificate {

  /** Parses one DER-encoded certificate. */
  @throws[CertificateException]
  def fromEncoded(der: Array[Byte]): OpenSslX509Certificate =
    new OpenSslX509Certificate(X509Support.parseCertificate(der))

  /** Copies an OpenSSL `X509*` (not consumed). */
  def fromNative(x: Ptr[Byte]): OpenSslX509Certificate = fromEncoded(X509Support.x509ToDer(x))

  /** A certificate of ours, or a foreign `X509Certificate` re-read from its encoding. */
  @throws[CertificateException]
  def of(cert: java.security.cert.Certificate): OpenSslX509Certificate = cert match {
    case c: OpenSslX509Certificate => c
    case c                         => fromEncoded(c.getEncoded())
  }
}

/** A public key held as its X.509 `SubjectPublicKeyInfo` encoding. */
final class OpenSslPublicKey(algorithm: String, encoded: Array[Byte]) extends PublicKey {
  override def getAlgorithm(): String = algorithm
  override def getFormat(): String = "X.509"
  override def getEncoded(): Array[Byte] = encoded.clone()

  override def equals(o: Any): Boolean = o match {
    case k: PublicKey => (this eq k) || java.util.Arrays.equals(encoded, k.getEncoded())
    case _            => false
  }
  override def hashCode(): Int = java.util.Arrays.hashCode(encoded)
  override def toString(): String = s"$algorithm public key, X.509 encoded (${encoded.length} bytes)"
}

/** A private key held as its PKCS#8 `PrivateKeyInfo` encoding. */
final class OpenSslPrivateKey(algorithm: String, encoded: Array[Byte]) extends java.security.PrivateKey {
  @volatile private var destroyed = false

  override def getAlgorithm(): String = algorithm
  override def getFormat(): String = "PKCS#8"
  override def getEncoded(): Array[Byte] = {
    if (destroyed) throw new IllegalStateException("Key is destroyed")
    encoded.clone()
  }

  override def destroy(): Unit = {
    java.util.Arrays.fill(encoded, 0.toByte)
    destroyed = true
  }
  override def isDestroyed(): Boolean = destroyed

  override def equals(o: Any): Boolean = o match {
    case k: java.security.PrivateKey =>
      (this eq k) || (!destroyed && java.util.Arrays.equals(encoded, k.getEncoded()))
    case _ => false
  }
  override def hashCode(): Int = java.util.Arrays.hashCode(encoded)
  override def toString(): String = s"$algorithm private key, PKCS#8 encoded"
}
