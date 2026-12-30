/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.security.auth.x500

import java.io.{ByteArrayOutputStream, IOException, InputStream}
import java.nio.charset.StandardCharsets
import java.security.Principal
import java.util.{Arrays, Locale}

import org.postgresql.internal.openssl.Der

/** JDK-shaped `javax.security.auth.x500.X500Principal` for Scala Native (missing from javalib).
  *
  * An X.500 distinguished name, kept as its DER encoding. Written in Scala from the Java SE
  * specification: names given as strings are parsed (RFC 1779 / RFC 2253 syntax with the JDK's
  * keywords) and encoded the way the JDK encodes them (PrintableString when possible, UTF8String
  * otherwise, IA5String for `DC` and `EMAILADDRESS`). `getName` produces the JDK's `RFC2253`,
  * `RFC1779` and `CANONICAL` forms; `equals` compares canonical forms, as the JDK does, so a
  * principal built from a string equals the issuer of a certificate with that name.
  */
final class X500Principal private (
    private val der: Array[Byte],
    private val rdns: Vector[Vector[X500Principal.Ava]]
) extends Principal
    with java.io.Serializable {

  private def this(p: (Array[Byte], Vector[Vector[X500Principal.Ava]])) = this(p._1, p._2)

  /** Creates a principal from a string in RFC 1779 or RFC 2253 format.
    *
    * @throws IllegalArgumentException
    *   if the name is improperly specified
    */
  def this(name: String) = this(X500Principal.fromString(name))

  /** Creates a principal from a string, with extra keyword-to-OID mappings. */
  def this(name: String, keywordMap: java.util.Map[String, String]) =
    this(X500Principal.fromString(name, keywordMap))

  /** Creates a principal from its ASN.1 DER encoding.
    *
    * @throws IllegalArgumentException
    *   if the encoding is improper
    */
  def this(name: Array[Byte]) = this(X500Principal.fromDer(name))

  /** Creates a principal by reading one DER-encoded name from the stream. */
  def this(is: InputStream) = this(X500Principal.fromStream(is))

  private lazy val canonical: String = X500Principal.format(rdns, X500Principal.CANONICAL)

  /** The name in RFC 2253 format. */
  override def getName(): String = getName(X500Principal.RFC2253)

  /** The name in the given format: `RFC1779`, `RFC2253` or `CANONICAL`. */
  def getName(format: String): String = {
    if (format != null) {
      if (format.equalsIgnoreCase(X500Principal.RFC1779))
        return X500Principal.format(rdns, X500Principal.RFC1779)
      if (format.equalsIgnoreCase(X500Principal.RFC2253))
        return X500Principal.format(rdns, X500Principal.RFC2253)
      if (format.equalsIgnoreCase(X500Principal.CANONICAL)) return canonical
    }
    throw new IllegalArgumentException("invalid format specified")
  }

  /** The name in the given format, with extra OID-to-keyword mappings (ignored for `CANONICAL`). */
  def getName(format: String, oidMap: java.util.Map[String, String]): String = {
    if (oidMap == null) throw new NullPointerException("oidMap cannot be null")
    if (format != null && format.equalsIgnoreCase(X500Principal.CANONICAL))
      throw new IllegalArgumentException("the CANONICAL format does not take an oidMap")
    getName(format)
  }

  /** The distinguished name in ASN.1 DER encoding. */
  def getEncoded(): Array[Byte] = der.clone()

  /** A user-friendly form of the name (`CN=Duke, OU=JavaSoft, O=Sun Microsystems, C=US`). */
  override def toString(): String = X500Principal.format(rdns, "TOSTRING")

  override def equals(o: Any): Boolean = o match {
    case that: X500Principal => (this eq that) || canonical == that.canonical
    case _                   => false
  }

  override def hashCode(): Int = canonical.hashCode
}

object X500Principal {

  /** RFC 1779 format of a distinguished name. */
  final val RFC1779 = "RFC1779"

  /** RFC 2253 format of a distinguished name. */
  final val RFC2253 = "RFC2253"

  /** Canonical format of a distinguished name. */
  final val CANONICAL = "CANONICAL"

  /** One attribute type and value: the type's OID and the DER tag and content of the value. */
  private[x500] final case class Ava(oid: String, tag: Int, value: Array[Byte]) {
    def encoded: Array[Byte] = Der.tlv(Der.SEQUENCE, Der.concat(Seq(Der.oid(oid), Der.tlv(tag, value))))
  }

  // The JDK's keyword tables (sun.security.x509.AVAKeyword).
  private val oidByKeyword: Map[String, String] = Map(
    "CN" -> "2.5.4.3",
    "C" -> "2.5.4.6",
    "L" -> "2.5.4.7",
    "S" -> "2.5.4.8",
    "ST" -> "2.5.4.8",
    "O" -> "2.5.4.10",
    "OU" -> "2.5.4.11",
    "T" -> "2.5.4.12",
    "IP" -> "1.3.6.1.4.1.42.2.11.2.1",
    "STREET" -> "2.5.4.9",
    "DC" -> "0.9.2342.19200300.100.1.25",
    "DNQUALIFIER" -> "2.5.4.46",
    "DNQ" -> "2.5.4.46",
    "SURNAME" -> "2.5.4.4",
    "GIVENNAME" -> "2.5.4.42",
    "INITIALS" -> "2.5.4.43",
    "GENERATION" -> "2.5.4.44",
    "EMAIL" -> "1.2.840.113549.1.9.1",
    "EMAILADDRESS" -> "1.2.840.113549.1.9.1",
    "UID" -> "0.9.2342.19200300.100.1.1",
    "SERIALNUMBER" -> "2.5.4.5"
  )

  private val rfc2253Keywords: Map[String, String] = Map(
    "2.5.4.3" -> "CN",
    "2.5.4.6" -> "C",
    "2.5.4.7" -> "L",
    "2.5.4.8" -> "ST",
    "2.5.4.10" -> "O",
    "2.5.4.11" -> "OU",
    "2.5.4.9" -> "STREET",
    "0.9.2342.19200300.100.1.25" -> "DC",
    "0.9.2342.19200300.100.1.1" -> "UID"
  )

  private val rfc1779Keywords: Map[String, String] = Map(
    "2.5.4.3" -> "CN",
    "2.5.4.6" -> "C",
    "2.5.4.7" -> "L",
    "2.5.4.8" -> "ST",
    "2.5.4.10" -> "O",
    "2.5.4.11" -> "OU",
    "2.5.4.9" -> "STREET"
  )

  private val defaultKeywords: Map[String, String] = Map(
    "2.5.4.3" -> "CN",
    "2.5.4.6" -> "C",
    "2.5.4.7" -> "L",
    "2.5.4.8" -> "ST",
    "2.5.4.10" -> "O",
    "2.5.4.11" -> "OU",
    "2.5.4.12" -> "T",
    "1.3.6.1.4.1.42.2.11.2.1" -> "IP",
    "2.5.4.9" -> "STREET",
    "0.9.2342.19200300.100.1.25" -> "DC",
    "2.5.4.46" -> "DNQUALIFIER",
    "2.5.4.4" -> "SURNAME",
    "2.5.4.42" -> "GIVENNAME",
    "2.5.4.43" -> "INITIALS",
    "2.5.4.44" -> "GENERATION",
    "1.2.840.113549.1.9.1" -> "EMAILADDRESS",
    "0.9.2342.19200300.100.1.1" -> "UID",
    "2.5.4.5" -> "SERIALNUMBER"
  )

  // ---- DER ----

  private def fromDer(name: Array[Byte]): (Array[Byte], Vector[Vector[Ava]]) = {
    if (name == null) throw new NullPointerException("provided null name")
    try {
      val seq = Der.read(name)
      if (seq.tag != Der.SEQUENCE || seq.next != name.length)
        throw new IOException("not a Name")
      val rdns = seq.children.map { set =>
        if (set.tag != Der.SET) throw new IOException("not a RelativeDistinguishedName")
        set.children.map { atv =>
          val parts = atv.children
          if (atv.tag != Der.SEQUENCE || parts.size != 2 || parts.head.tag != Der.OID)
            throw new IOException("not an AttributeTypeAndValue")
          Ava(Der.oidToString(parts.head.content), parts(1).tag, parts(1).content)
        }.toVector
      }.toVector
      (name.clone(), rdns)
    } catch {
      case e: IOException =>
        val iae = new IllegalArgumentException("improperly specified input name")
        iae.initCause(e)
        throw iae
    }
  }

  private def fromStream(is: InputStream): (Array[Byte], Vector[Vector[Ava]]) = {
    if (is == null) throw new NullPointerException("provided null input stream")
    try {
      val out = new ByteArrayOutputStream()
      val tag = is.read()
      val len0 = is.read()
      if (tag < 0 || len0 < 0) throw new IOException("EOF")
      out.write(tag)
      out.write(len0)
      var len = len0
      if (len0 >= 0x80) {
        len = 0
        var n = len0 & 0x7f
        while (n > 0) {
          val b = is.read()
          if (b < 0) throw new IOException("EOF")
          out.write(b)
          len = (len << 8) | b
          n -= 1
        }
      }
      var i = 0
      while (i < len) {
        val b = is.read()
        if (b < 0) throw new IOException("EOF")
        out.write(b)
        i += 1
      }
      fromDer(out.toByteArray)
    } catch {
      case e: IOException =>
        val iae = new IllegalArgumentException("improperly specified input stream")
        iae.initCause(e)
        throw iae
    }
  }

  private def encode(rdns: Vector[Vector[Ava]]): Array[Byte] =
    Der.tlv(
      Der.SEQUENCE,
      Der.concat(rdns.map { rdn =>
        // DER: the members of a SET OF sorted by their encodings
        val encodings = rdn.map(_.encoded).sortWith((a, b) => Arrays.compareUnsigned(a, b) < 0)
        Der.tlv(Der.SET, Der.concat(encodings))
      })
    )

  // ---- strings ----

  private def fromString(name: String): (Array[Byte], Vector[Vector[Ava]]) =
    fromString(name, java.util.Collections.emptyMap[String, String]())

  private def fromString(
      name: String,
      keywordMap: java.util.Map[String, String]
  ): (Array[Byte], Vector[Vector[Ava]]) = {
    if (name == null) throw new NullPointerException("provided null name")
    if (keywordMap == null) throw new NullPointerException("provided null keywordMap")
    try {
      val rdns = new Parser(name, keywordMap).parse().reverse // string order is most specific first
      (encode(rdns), rdns)
    } catch {
      case e: IOException =>
        val iae = new IllegalArgumentException("improperly specified input name: " + name)
        iae.initCause(e)
        throw iae
    }
  }

  private def isPrintableStringChar(c: Char): Boolean =
    (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') ||
      " '()+,-./:=?".indexOf(c) >= 0

  private final class Parser(s: String, keywordMap: java.util.Map[String, String]) {
    private var pos = 0

    private def fail(msg: String): Nothing = throw new IOException(msg)
    private def peek: Int = if (pos < s.length) s.charAt(pos) else -1
    private def skipSpaces(): Unit = while (pos < s.length && s.charAt(pos) == ' ') pos += 1

    def parse(): Vector[Vector[Ava]] = {
      val out = Vector.newBuilder[Vector[Ava]]
      skipSpaces()
      if (pos == s.length) return Vector.empty
      var more = true
      while (more) {
        out += parseRdn()
        skipSpaces()
        if (pos == s.length) more = false
        else if (peek == ',' || peek == ';') { pos += 1; skipSpaces() }
        else fail("expected separator at " + pos)
      }
      out.result()
    }

    private def parseRdn(): Vector[Ava] = {
      val avas = Vector.newBuilder[Ava]
      avas += parseAva()
      skipSpaces()
      while (peek == '+') {
        pos += 1
        skipSpaces()
        avas += parseAva()
        skipSpaces()
      }
      avas.result()
    }

    private def parseAva(): Ava = {
      val start = pos
      while (pos < s.length && s.charAt(pos) != '=') pos += 1
      if (pos == s.length) fail("missing '='")
      val keyword = s.substring(start, pos).trim
      pos += 1
      if (keyword.isEmpty) fail("empty keyword")
      val oid = keywordOid(keyword)
      skipSpaces()
      if (peek == '#') {
        pos += 1
        val hs = pos
        while (pos < s.length && Character.digit(s.charAt(pos), 16) >= 0) pos += 1
        val hex = s.substring(hs, pos)
        if (hex.isEmpty || hex.length % 2 != 0) fail("bad hex value")
        val bytes = new Array[Byte](hex.length / 2)
        var i = 0
        while (i < bytes.length) {
          bytes(i) = Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16).toByte
          i += 1
        }
        val tlv = Der.read(bytes)
        if (tlv.next != bytes.length) fail("bad hex value")
        Ava(oid, tlv.tag, tlv.content)
      } else {
        val value = if (peek == '"') quoted() else unquoted()
        Ava(oid, valueTag(oid, value), value.getBytes(StandardCharsets.UTF_8))
      }
    }

    private def keywordOid(keyword: String): String = {
      val upper = keyword.toUpperCase(Locale.ENGLISH)
      val mapped = keywordMap.get(keyword)
      if (mapped != null) mapped
      else if (upper.startsWith("OID.")) checkOid(keyword.substring(4))
      else if (keyword.nonEmpty && Character.isDigit(keyword.charAt(0))) checkOid(keyword)
      else oidByKeyword.getOrElse(upper, fail("Invalid keyword \"" + keyword + "\""))
    }

    private def checkOid(oid: String): String = {
      Der.oidFromString(oid)
      oid
    }

    private def quoted(): String = {
      pos += 1
      val sb = new java.lang.StringBuilder
      while (pos < s.length && s.charAt(pos) != '"') {
        if (s.charAt(pos) == '\\') escape(sb)
        else { sb.append(s.charAt(pos)); pos += 1 }
      }
      if (pos == s.length) fail("unterminated quoted value")
      pos += 1
      sb.toString
    }

    private def unquoted(): String = {
      val sb = new java.lang.StringBuilder
      var keepUntil = 0 // length of the value up to the last escaped character
      while (pos < s.length && ",;+".indexOf(s.charAt(pos)) < 0) {
        val c = s.charAt(pos)
        if (c == '\\') {
          escape(sb)
          keepUntil = sb.length
        } else if (c == '"' || c == '<' || c == '>' || c == '=') fail("unescaped " + c)
        else { sb.append(c); pos += 1 }
      }
      var end = sb.length
      while (end > keepUntil && sb.charAt(end - 1) == ' ') end -= 1 // unescaped trailing spaces
      sb.substring(0, end)
    }

    /** `\` followed by a special character, or by hex pairs (UTF-8 bytes). */
    private def escape(sb: java.lang.StringBuilder): Unit = {
      pos += 1
      if (pos == s.length) fail("trailing backslash")
      if (isHexPair(pos)) {
        val bytes = new ByteArrayOutputStream()
        bytes.write(Integer.parseInt(s.substring(pos, pos + 2), 16))
        pos += 2
        while (pos + 2 < s.length && s.charAt(pos) == '\\' && isHexPair(pos + 1)) {
          bytes.write(Integer.parseInt(s.substring(pos + 1, pos + 3), 16))
          pos += 3
        }
        sb.append(new String(bytes.toByteArray, StandardCharsets.UTF_8))
      } else {
        sb.append(s.charAt(pos))
        pos += 1
      }
    }

    private def isHexPair(i: Int): Boolean =
      i + 1 < s.length && Character.digit(s.charAt(i), 16) >= 0 &&
        Character.digit(s.charAt(i + 1), 16) >= 0
  }

  private def valueTag(oid: String, value: String): Int = oid match {
    case "0.9.2342.19200300.100.1.25" | "1.2.840.113549.1.9.1" => Der.IA5_STRING
    case "2.5.4.6" | "2.5.4.46" | "2.5.4.5"                     => Der.PRINTABLE_STRING
    case _ =>
      if (value.forall(isPrintableStringChar)) Der.PRINTABLE_STRING else Der.UTF8_STRING
  }

  // ---- formatting ----

  private def isString(tag: Int, canonical: Boolean): Boolean = tag match {
    case Der.PRINTABLE_STRING | Der.T61_STRING | Der.IA5_STRING | Der.BMP_STRING |
        Der.UTF8_STRING | 0x1b /* GeneralString */ =>
      true
    case Der.UNIVERSAL_STRING => canonical
    case _                    => false
  }

  private def decode(tag: Int, value: Array[Byte]): String = tag match {
    case Der.UTF8_STRING      => new String(value, StandardCharsets.UTF_8)
    case Der.BMP_STRING       => new String(value, StandardCharsets.UTF_16BE)
    case Der.T61_STRING       => new String(value, StandardCharsets.ISO_8859_1)
    case Der.UNIVERSAL_STRING =>
      val sb = new java.lang.StringBuilder
      var i = 0
      while (i + 3 < value.length) {
        sb.appendCodePoint(
          ((value(i) & 0xff) << 24) | ((value(i + 1) & 0xff) << 16) |
            ((value(i + 2) & 0xff) << 8) | (value(i + 3) & 0xff)
        )
        i += 4
      }
      sb.toString
    case _ => new String(value, StandardCharsets.ISO_8859_1)
  }

  private def hexValue(ava: Ava): String = "#" + Der.hex(Der.tlv(ava.tag, ava.value))

  private def escape2253(v: String): String = {
    val sb = new java.lang.StringBuilder
    var i = 0
    while (i < v.length) {
      val c = v.charAt(i)
      if (",=+<>#;\"\\".indexOf(c) >= 0) sb.append('\\').append(c)
      else if (c == '\u0000') sb.append("\\00")
      else sb.append(c)
      i += 1
    }
    // leading and trailing spaces must be escaped
    var lead = 0
    while (lead < sb.length && sb.charAt(lead) == ' ') lead += 1
    var out = sb.toString
    if (lead > 0) out = "\\ " * lead + out.substring(lead)
    var trail = 0
    while (trail < out.length && out.charAt(out.length - 1 - trail) == ' ' &&
      !(out.length - 2 - trail >= 0 && out.charAt(out.length - 2 - trail) == '\\')) trail += 1
    if (trail > 0) out = out.substring(0, out.length - trail) + "\\ " * trail
    out
  }

  private def quote1779(v: String): String =
    if (v.isEmpty || v.exists(c => ",+=\n<>#;\\\"".indexOf(c) >= 0) ||
      v.startsWith(" ") || v.endsWith(" "))
      "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    else v

  private def canonicalValue(ava: Ava): String = {
    var v = decode(ava.tag, ava.value)
    v = escape2253(v.trim.replaceAll("\\s+", " "))
      .replace("\\ ", " ")
      .trim
    v = v.toUpperCase(Locale.US).toLowerCase(Locale.US)
    if (v.exists(_ > 0x7f)) org.virtuslab.jdbc.postgres.internal.Normalizer.normalize(v, org.virtuslab.jdbc.postgres.internal.Normalizer.Form.NFKD)
    else v
  }

  private[x500] def format(rdns: Vector[Vector[Ava]], fmt: String): String = {
    def ava(a: Ava): String = fmt match {
      case RFC2253 =>
        rfc2253Keywords.get(a.oid) match {
          case Some(k) if isString(a.tag, false) => k + "=" + escape2253(decode(a.tag, a.value))
          case Some(k)                           => k + "=" + hexValue(a)
          case None                              => a.oid + "=" + hexValue(a)
        }
      case CANONICAL =>
        rfc2253Keywords.get(a.oid) match {
          case Some(k) if isString(a.tag, true) =>
            k.toLowerCase(Locale.US) + "=" + canonicalValue(a)
          case Some(k) => k.toLowerCase(Locale.US) + "=" + hexValue(a)
          case None    => a.oid + "=" + hexValue(a)
        }
      case RFC1779 =>
        rfc1779Keywords.get(a.oid) match {
          case Some(k) if isString(a.tag, false) => k + "=" + quote1779(decode(a.tag, a.value))
          case Some(k)                           => k + "=" + hexValue(a)
          case None                              => "OID." + a.oid + "=" + hexValue(a)
        }
      case _ =>
        defaultKeywords.get(a.oid) match {
          case Some(k) if isString(a.tag, false) => k + "=" + quote1779(decode(a.tag, a.value))
          case Some(k)                           => k + "=" + hexValue(a)
          case None                              => "OID." + a.oid + "=" + hexValue(a)
        }
    }
    val sep = if (fmt == RFC2253 || fmt == CANONICAL) "," else ", "
    val plus = if (fmt == RFC2253 || fmt == CANONICAL) "+" else " + "
    rdns.reverse
      .map { rdn =>
        val parts = rdn.map(ava)
        (if (fmt == CANONICAL) parts.sorted else parts).mkString(plus)
      }
      .mkString(sep)
  }
}
