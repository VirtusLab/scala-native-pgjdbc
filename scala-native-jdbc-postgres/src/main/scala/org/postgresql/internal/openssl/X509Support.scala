/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.internal.openssl

import java.io.IOException
import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.security.cert.CertificateException
import java.util.{ArrayList, Arrays, Collections, List => JList}

import scala.scalanative.unsafe._
import scala.scalanative.unsigned._

import LibX509._

/** OpenSSL helpers shared by the certificate, key and TLS shims: error text, DER conversions, and
  * the eager extraction of everything `java.security.cert.X509Certificate` exposes. Not part of
  * pgjdbc.
  *
  * Java objects never hold native handles: a certificate or key is kept as its DER encoding and
  * converted to an `X509*` / `EVP_PKEY*` for the duration of one call (Scala Native has no
  * finalizers to free long-lived handles).
  */
object X509Support {

  /** Drains OpenSSL's error queue into one string (empty when the queue is empty). */
  def errors(): String = {
    val sb = new java.lang.StringBuilder
    val buf = stackalloc[Byte](256)
    var e = ERR_get_error()
    while (e != 0.toUSize) {
      ERR_error_string_n(e, buf, 256.toUSize)
      if (sb.length() > 0) sb.append("; ")
      sb.append(fromCString(buf))
      e = ERR_get_error()
    }
    sb.toString
  }

  def errorsOr(fallback: String): String = {
    val e = errors()
    if (e.isEmpty) fallback else e
  }

  /** Copies `n` bytes at `p`. */
  def copyOut(p: Ptr[Byte], n: Int): Array[Byte] = {
    val out = new Array[Byte](n)
    var i = 0
    while (i < n) { out(i) = p(i); i += 1 }
    out
  }

  /** Runs an `i2d_*` encoder twice (size, then data) and returns the DER. */
  def i2d(encode: Ptr[Ptr[Byte]] => CInt): Array[Byte] = {
    val n = encode(null)
    if (n <= 0) throw new IllegalStateException("DER encoding failed: " + errors())
    val out = new Array[Byte](n)
    val pp = stackalloc[Ptr[Byte]]()
    !pp = out.at(0)
    encode(pp)
    out
  }

  /** Runs a `d2i_*` decoder over the whole of `der`; null on failure. */
  def d2i(der: Array[Byte])(decode: (Ptr[Ptr[Byte]], CLong) => Ptr[Byte]): Ptr[Byte] =
    if (der == null || der.length == 0) null
    else {
      val pp = stackalloc[Ptr[Byte]]()
      !pp = der.at(0)
      decode(pp, der.length.toSize)
    }

  def x509FromDer(der: Array[Byte]): Ptr[Byte] =
    d2i(der)((pp, n) => d2i_X509(null, pp, n))

  def x509ToDer(x: Ptr[Byte]): Array[Byte] = i2d(pp => i2d_X509(x, pp))

  def nameToDer(name: Ptr[Byte]): Array[Byte] = i2d(pp => i2d_X509_NAME(name, pp))

  def obj2txt(obj: Ptr[Byte]): String = {
    val buf = stackalloc[Byte](256)
    val n = OBJ_obj2txt(buf, 256, obj, 1)
    if (n <= 0) "" else fromCString(buf)
  }

  def asn1Bytes(s: Ptr[Byte]): Array[Byte] =
    if (s == null) null else copyOut(ASN1_STRING_get0_data(s), ASN1_STRING_length(s))

  /** Applies `f` to a memory BIO over `bytes`, freeing it afterwards. */
  def withBio[A](bytes: Array[Byte])(f: Ptr[Byte] => A): A = {
    val data = if (bytes.length == 0) new Array[Byte](1) else bytes
    val bio = BIO_new_mem_buf(data.at(0), bytes.length)
    try f(bio)
    finally BIO_free(bio)
  }

  private val PemBegin = "-----BEGIN".getBytes(StandardCharsets.US_ASCII)

  private def containsPem(bytes: Array[Byte]): Boolean = {
    var i = 0
    while (i + PemBegin.length <= bytes.length) {
      var j = 0
      while (j < PemBegin.length && bytes(i + j) == PemBegin(j)) j += 1
      if (j == PemBegin.length) return true
      i += 1
    }
    false
  }

  /** DER encodings of every certificate in `bytes`: PEM (any number, text between them ignored) or
    * concatenated DER, as `CertificateFactory.generateCertificates` accepts.
    */
  @throws[CertificateException]
  def readCertificates(bytes: Array[Byte]): List[Array[Byte]] = {
    ERR_clear_error()
    if (bytes.length == 0) Nil
    else if (containsPem(bytes)) {
      val out = List.newBuilder[Array[Byte]]
      withBio(bytes) { bio =>
        var x = PEM_read_bio_X509(bio, null, null, null)
        while (x != null) {
          try out += x509ToDer(x)
          finally X509_free(x)
          x = PEM_read_bio_X509(bio, null, null, null)
        }
      }
      ERR_clear_error() // PEM_read_bio_X509 ends with "no start line"
      out.result()
    } else {
      val out = List.newBuilder[Array[Byte]]
      var p = 0
      while (p < bytes.length) {
        val tlv =
          try Der.read(bytes, p, bytes.length)
          catch {
            case e: IOException =>
              throw new CertificateException("Could not parse certificate: " + e, e)
          }
        val der = tlv.encoded
        val x = x509FromDer(der)
        if (x == null)
          throw new CertificateException("Could not parse certificate: " + errorsOr("bad DER"))
        X509_free(x)
        out += der
        p = tlv.next
      }
      out.result()
    }
  }

  /** `struct tm` fields filled by `ASN1_TIME_to_tm`, as epoch milliseconds (UTC). */
  def asn1TimeMillis(t: Ptr[Byte]): Long = {
    val tm = stackalloc[CInt](16)
    if (ASN1_TIME_to_tm(t, tm.asInstanceOf[Ptr[Byte]]) != 1)
      throw new IllegalStateException("bad certificate time: " + errors())
    val dt = java.time.LocalDateTime.of(tm(5) + 1900, tm(4) + 1, tm(3), tm(2), tm(1), tm(0))
    dt.toEpochSecond(java.time.ZoneOffset.UTC) * 1000L
  }

  /** JDK names of OpenSSL key types. */
  def keyAlgorithm(pkey: Ptr[Byte]): String = {
    val name = fromCString(EVP_PKEY_get0_type_name(pkey))
    name.toUpperCase(java.util.Locale.ROOT) match {
      case "RSA"                => "RSA"
      case "RSA-PSS" | "RSASSA-PSS" => "RSASSA-PSS"
      case "EC"                 => "EC"
      case "DSA"                => "DSA"
      case "ED25519" | "ED448"  => "EdDSA"
      case "X25519" | "X448"    => "XDH"
      case "DH" | "DHX"         => "DH"
      case _                    => name
    }
  }

  /** JDK signature algorithm names by OID (`X509Certificate.getSigAlgName`). */
  val sigAlgNames: Map[String, String] = Map(
    "1.2.840.113549.1.1.2" -> "MD2withRSA",
    "1.2.840.113549.1.1.4" -> "MD5withRSA",
    "1.2.840.113549.1.1.5" -> "SHA1withRSA",
    "1.2.840.113549.1.1.14" -> "SHA224withRSA",
    "1.2.840.113549.1.1.11" -> "SHA256withRSA",
    "1.2.840.113549.1.1.12" -> "SHA384withRSA",
    "1.2.840.113549.1.1.13" -> "SHA512withRSA",
    "1.2.840.113549.1.1.15" -> "SHA512/224withRSA",
    "1.2.840.113549.1.1.16" -> "SHA512/256withRSA",
    "1.2.840.113549.1.1.10" -> "RSASSA-PSS",
    "2.16.840.1.101.3.4.3.13" -> "SHA3-224withRSA",
    "2.16.840.1.101.3.4.3.14" -> "SHA3-256withRSA",
    "2.16.840.1.101.3.4.3.15" -> "SHA3-384withRSA",
    "2.16.840.1.101.3.4.3.16" -> "SHA3-512withRSA",
    "1.2.840.10045.4.1" -> "SHA1withECDSA",
    "1.2.840.10045.4.3.1" -> "SHA224withECDSA",
    "1.2.840.10045.4.3.2" -> "SHA256withECDSA",
    "1.2.840.10045.4.3.3" -> "SHA384withECDSA",
    "1.2.840.10045.4.3.4" -> "SHA512withECDSA",
    "2.16.840.1.101.3.4.3.9" -> "SHA3-224withECDSA",
    "2.16.840.1.101.3.4.3.10" -> "SHA3-256withECDSA",
    "2.16.840.1.101.3.4.3.11" -> "SHA3-384withECDSA",
    "2.16.840.1.101.3.4.3.12" -> "SHA3-512withECDSA",
    "1.2.840.10040.4.3" -> "SHA1withDSA",
    "2.16.840.1.101.3.4.3.1" -> "SHA224withDSA",
    "2.16.840.1.101.3.4.3.2" -> "SHA256withDSA",
    "1.3.101.112" -> "Ed25519",
    "1.3.101.113" -> "Ed448"
  )

  /** Everything an `X509Certificate` exposes, read once from the DER. */
  final class CertInfo(val encoded: Array[Byte]) {
    var version: Int = 0
    var serial: BigInteger = BigInteger.ZERO
    var subject: Array[Byte] = null
    var issuer: Array[Byte] = null
    var notBefore: Long = 0L
    var notAfter: Long = 0L
    var tbs: Array[Byte] = null
    var signature: Array[Byte] = null
    var sigAlgOid: String = null
    var sigAlgParams: Array[Byte] = null
    var publicKey: Array[Byte] = null
    var publicKeyAlgorithm: String = null
    var keyUsage: Array[Boolean] = null
    var extendedKeyUsage: JList[String] = null
    var basicConstraints: Int = -1
    var subjectAltNames: JList[JList[AnyRef]] = null
    var issuerAltNames: JList[JList[AnyRef]] = null
    var criticalOids: java.util.Set[String] = null
    var nonCriticalOids: java.util.Set[String] = null
    var extensionValues: java.util.Map[String, Array[Byte]] = null
    var unsupportedCritical: Boolean = false
    var issuerUniqueId: Array[Boolean] = null
    var subjectUniqueId: Array[Boolean] = null
  }

  @throws[CertificateException]
  def parseCertificate(der: Array[Byte]): CertInfo = {
    ERR_clear_error()
    val x = x509FromDer(der)
    if (x == null)
      throw new CertificateException("Could not parse certificate: " + errorsOr("bad DER"))
    try {
      val info = new CertInfo(x509ToDer(x))
      info.version = X509_get_version(x).toInt + 1
      val serialDer = Der.read(i2d(pp => i2d_ASN1_INTEGER(X509_get0_serialNumber(x), pp)))
      info.serial = new BigInteger(serialDer.content)
      info.subject = nameToDer(X509_get_subject_name(x))
      info.issuer = nameToDer(X509_get_issuer_name(x))
      info.notBefore = asn1TimeMillis(X509_get0_notBefore(x))
      info.notAfter = asn1TimeMillis(X509_get0_notAfter(x))
      info.tbs = i2d(pp => i2d_re_X509_tbs(x, pp))
      val psig = stackalloc[Ptr[Byte]]()
      val palg = stackalloc[Ptr[Byte]]()
      X509_get0_signature(psig, palg, x)
      info.signature = asn1Bytes(!psig)
      val algDer = Der.read(i2d(pp => i2d_X509_ALGOR(!palg, pp)))
      val algParts = algDer.children
      info.sigAlgOid = Der.oidToString(algParts.head.content)
      info.sigAlgParams = if (algParts.size > 1) algParts(1).encoded else null
      val pkey = X509_get0_pubkey(x)
      if (pkey != null) {
        info.publicKey = i2d(pp => i2d_PUBKEY(pkey, pp))
        info.publicKeyAlgorithm = keyAlgorithm(pkey)
      }
      val flags = X509_get_extension_flags(x).toInt
      if ((flags & Const.EXFLAG_KUSAGE) != 0) {
        val ku = X509_get_key_usage(x).toInt
        val bits = Array(0x80, 0x40, 0x20, 0x10, 0x08, 0x04, 0x02, 0x01, 0x8000)
        info.keyUsage = bits.map(b => (ku & b) != 0)
      }
      if ((flags & Const.EXFLAG_BCONS) != 0 && (flags & Const.EXFLAG_CA) != 0) {
        val pl = X509_get_pathlen(x).toLong
        info.basicConstraints = if (pl < 0) Int.MaxValue else pl.toInt
      }
      info.unsupportedCritical = (flags & Const.EXFLAG_CRITICAL) != 0
      val eku = X509_get_ext_d2i(x, Const.NID_ext_key_usage, null, null)
      if (eku != null) {
        val list = new ArrayList[String]()
        var i = 0
        val n = OPENSSL_sk_num(eku)
        while (i < n) { list.add(obj2txt(OPENSSL_sk_value(eku, i))); i += 1 }
        EXTENDED_KEY_USAGE_free(eku)
        info.extendedKeyUsage = Collections.unmodifiableList(list)
      }
      info.subjectAltNames = generalNames(x, Const.NID_subject_alt_name)
      info.issuerAltNames = generalNames(x, Const.NID_issuer_alt_name)
      val critical = new java.util.TreeSet[String]()
      val nonCritical = new java.util.TreeSet[String]()
      val values = new java.util.HashMap[String, Array[Byte]]()
      val count = X509_get_ext_count(x)
      var i = 0
      while (i < count) {
        val ext = X509_get_ext(x, i)
        val oid = obj2txt(X509_EXTENSION_get_object(ext))
        if (X509_EXTENSION_get_critical(ext) == 1) critical.add(oid) else nonCritical.add(oid)
        values.put(oid, i2d(pp => i2d_ASN1_OCTET_STRING(X509_EXTENSION_get_data(ext), pp)))
        i += 1
      }
      if (count > 0) {
        info.criticalOids = critical
        info.nonCriticalOids = nonCritical
      }
      info.extensionValues = values
      val piuid = stackalloc[Ptr[Byte]]()
      val psuid = stackalloc[Ptr[Byte]]()
      X509_get0_uids(x, piuid, psuid)
      info.issuerUniqueId = bitString(!piuid)
      info.subjectUniqueId = bitString(!psuid)
      info
    } catch {
      case e: CertificateException => throw e
      case e: Exception =>
        throw new CertificateException("Could not parse certificate: " + e, e)
    } finally {
      X509_free(x)
      ERR_clear_error()
    }
  }

  private def bitString(s: Ptr[Byte]): Array[Boolean] =
    if (s == null) null
    else {
      val bytes = asn1Bytes(s)
      val out = new Array[Boolean](bytes.length * 8)
      var i = 0
      while (i < out.length) {
        out(i) = (bytes(i / 8) & (0x80 >> (i % 8))) != 0
        i += 1
      }
      out
    }

  /** `getSubjectAlternativeNames` / `getIssuerAlternativeNames`: type id and value per entry, as
    * the JDK formats them (strings for rfc822, DNS, URI, directory name, IP and registered id; the
    * DER of the `GeneralName` otherwise).
    */
  private def generalNames(x: Ptr[Byte], nid: Int): JList[JList[AnyRef]] = {
    val names = X509_get_ext_d2i(x, nid, null, null)
    if (names == null) null
    else
      try {
        val out = new ArrayList[JList[AnyRef]]()
        val n = OPENSSL_sk_num(names)
        val ptype = stackalloc[CInt]()
        var i = 0
        while (i < n) {
          val gn = OPENSSL_sk_value(names, i)
          val v = GENERAL_NAME_get0_value(gn, ptype)
          val tpe = !ptype
          val value: AnyRef = tpe match {
            case Const.GEN_EMAIL | Const.GEN_DNS | Const.GEN_URI =>
              new String(asn1Bytes(v), StandardCharsets.US_ASCII)
            case Const.GEN_IPADD =>
              val b = asn1Bytes(v)
              if (b.length == 4 || b.length == 16) ipToString(b)
              else Der.hex(b)
            case Const.GEN_DIRNAME =>
              new javax.security.auth.x500.X500Principal(nameToDer(v)).getName()
            case Const.GEN_RID => obj2txt(v)
            case _             => i2d(pp => i2d_GENERAL_NAME(gn, pp))
          }
          val entry = new ArrayList[AnyRef](2)
          entry.add(Integer.valueOf(tpe))
          entry.add(value)
          out.add(Collections.unmodifiableList(entry))
          i += 1
        }
        Collections.unmodifiableList(out)
      } finally GENERAL_NAMES_free(names)
  }

  /** IPv4 dotted quad, or IPv6 in the JDK's uncompressed `getHostAddress` form. */
  def ipToString(b: Array[Byte]): String =
    if (b.length == 4) s"${b(0) & 0xff}.${b(1) & 0xff}.${b(2) & 0xff}.${b(3) & 0xff}"
    else {
      val sb = new java.lang.StringBuilder
      var i = 0
      while (i < 16) {
        if (i > 0) sb.append(':')
        sb.append(Integer.toHexString(((b(i) & 0xff) << 8) | (b(i + 1) & 0xff)))
        i += 2
      }
      sb.toString
    }

  /** `true` when `a` and `b` encode the same `X509_NAME` under OpenSSL's canonical comparison. */
  def sameName(a: Array[Byte], b: Array[Byte]): Boolean = {
    val na = d2i(a)((pp, n) => d2i_X509_NAME(null, pp, n))
    val nb = d2i(b)((pp, n) => d2i_X509_NAME(null, pp, n))
    try na != null && nb != null && X509_NAME_cmp(na, nb) == 0
    finally {
      if (na != null) X509_NAME_free(na)
      if (nb != null) X509_NAME_free(nb)
      ERR_clear_error()
    }
  }

  def bytesEqual(a: Array[Byte], b: Array[Byte]): Boolean = Arrays.equals(a, b)
}
