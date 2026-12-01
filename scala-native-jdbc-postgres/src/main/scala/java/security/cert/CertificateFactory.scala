/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security.cert

import java.io.{InputStream, IOException}
import java.security.{NoSuchProviderException}
import java.util.{ArrayList, Collection, Collections, List => JList, Locale, Objects}

import org.postgresql.internal.openssl.{OpenSsl, OpenSslX509Certificate, X509Support}

/** JDK-shaped `java.security.cert.CertificateFactory` for Scala Native (missing from javalib).
  *
  * Only type `X.509` (alias `X509`), backed by OpenSSL: PEM input (any number of certificates, text
  * between them ignored) or DER. `generateCertificate` returns the first certificate of the stream
  * and, like the JDK, fails on a stream without one. CRLs and PKCS#7 / PkiPath encodings are not
  * supported.
  */
class CertificateFactory private (`type`: String) {

  final def getType(): String = `type`

  @throws[CertificateException]
  final def generateCertificate(inStream: InputStream): Certificate = {
    val ders = read(inStream)
    if (ders.isEmpty)
      throw new CertificateException("Could not parse certificate: java.io.IOException: Empty input")
    OpenSslX509Certificate.fromEncoded(ders.head)
  }

  @throws[CertificateException]
  final def generateCertificates(inStream: InputStream): Collection[_ <: Certificate] = {
    val out = new ArrayList[X509Certificate]()
    read(inStream).foreach(d => out.add(OpenSslX509Certificate.fromEncoded(d)))
    out
  }

  @throws[CertificateException]
  final def generateCertPath(certificates: JList[_ <: Certificate]): CertPath = {
    Objects.requireNonNull(certificates)
    val it = certificates.iterator()
    while (it.hasNext()) {
      if (!it.next().isInstanceOf[X509Certificate])
        throw new CertificateException("List is not all X509Certificates")
    }
    new SimpleCertPath(certificates)
  }

  final def getCertPathEncodings(): java.util.Iterator[String] =
    Collections.emptyIterator[String]()

  private def read(in: InputStream): List[Array[Byte]] = {
    if (in == null) throw new CertificateException("Missing input stream")
    val bytes =
      try in.readAllBytes()
      catch { case e: IOException => throw new CertificateException(e) }
    X509Support.readCertificates(bytes)
  }
}

object CertificateFactory {

  @throws[CertificateException]
  final def getInstance(`type`: String): CertificateFactory = {
    Objects.requireNonNull(`type`, "null type name")
    val t = `type`.toUpperCase(Locale.ROOT)
    if (t != "X.509" && t != "X509")
      throw new CertificateException(`type` + " not found")
    new CertificateFactory(`type`)
  }

  @throws[CertificateException]
  @throws[NoSuchProviderException]
  final def getInstance(`type`: String, provider: String): CertificateFactory = {
    if (provider == null || provider.isEmpty) throw new IllegalArgumentException("missing provider")
    if (!OpenSsl.SunProviders.contains(provider))
      throw new NoSuchProviderException("no such provider: " + provider)
    getInstance(`type`)
  }
}
