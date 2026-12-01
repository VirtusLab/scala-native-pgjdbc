/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security.cert

import java.util.{Collections, Iterator => JIterator, List => JList}

/** JDK-shaped `java.security.cert.CertPath` for Scala Native (missing from javalib).
  *
  * An immutable sequence of certificates. Declared for `CertPathValidatorException.getCertPath`;
  * only the `X.509` type with no encodings is created by the shims
  * (`CertificateFactory.generateCertPath`).
  */
abstract class CertPath protected (`type`: String) extends java.io.Serializable {

  /** The type of the certificates in this path, e.g. `X.509`. */
  def getType(): String = `type`

  /** The names of the supported encodings, first the default one. */
  def getEncodings(): JIterator[String]

  /** The certificates, first the target, as an unmodifiable list. */
  def getCertificates(): JList[_ <: Certificate]

  /** The encoded form in the default encoding. */
  @throws[CertificateEncodingException]
  def getEncoded(): Array[Byte]

  /** The encoded form in the given encoding. */
  @throws[CertificateEncodingException]
  def getEncoded(encoding: String): Array[Byte]

  override def equals(other: Any): Boolean = other match {
    case that: CertPath =>
      (this eq that) || (that.getType() == getType() && getCertificates() == that.getCertificates())
    case _ => false
  }

  override def hashCode(): Int = 31 * getType().hashCode + getCertificates().hashCode()

  override def toString(): String = {
    val sb = new java.lang.StringBuilder
    sb.append("\n").append(getType()).append(" Cert Path: length: ")
      .append(getCertificates().size()).append(".\n")
    sb.append("[\n")
    var i = 1
    val it = getCertificates().iterator()
    while (it.hasNext()) {
      sb.append("=========================================================Certificate ")
        .append(i).append(" start.\n")
      sb.append(it.next().toString)
      sb.append("\n=========================================================Certificate ")
        .append(i).append(" end.\n\n\n")
      i += 1
    }
    sb.append("\n]")
    sb.toString
  }
}

private[cert] final class SimpleCertPath(certs: JList[_ <: Certificate]) extends CertPath("X.509") {
  private val list = Collections.unmodifiableList(new java.util.ArrayList[Certificate](certs))

  def getEncodings(): JIterator[String] = Collections.emptyIterator[String]()

  def getCertificates(): JList[_ <: Certificate] = list

  def getEncoded(): Array[Byte] =
    throw new CertificateEncodingException("Scala Native: CertPath encodings are not supported")

  def getEncoded(encoding: String): Array[Byte] =
    throw new CertificateEncodingException("unsupported encoding: " + encoding)
}
