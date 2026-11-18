/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.internal.openssl

import java.io.{ByteArrayOutputStream, IOException}

/** Minimal DER reader and writer for the few structures the JCA shims take apart or build in Scala
  * (distinguished names, `AlgorithmIdentifier`s, `EncryptedPrivateKeyInfo`, PBES2 parameters).
  * Not part of pgjdbc. Everything else is parsed by OpenSSL.
  */
object Der {

  final val INTEGER = 0x02
  final val BIT_STRING = 0x03
  final val OCTET_STRING = 0x04
  final val NULL = 0x05
  final val OID = 0x06
  final val UTF8_STRING = 0x0c
  final val PRINTABLE_STRING = 0x13
  final val T61_STRING = 0x14
  final val IA5_STRING = 0x16
  final val VISIBLE_STRING = 0x1a
  final val UNIVERSAL_STRING = 0x1c
  final val BMP_STRING = 0x1e
  final val SEQUENCE = 0x30
  final val SET = 0x31

  /** One TLV: `tag`, and the content at `bytes(start until end)`; `next` is the offset after it. */
  final case class Tlv(bytes: Array[Byte], offset: Int, tag: Int, start: Int, end: Int) {
    def next: Int = end
    def content: Array[Byte] = java.util.Arrays.copyOfRange(bytes, start, end)
    def encoded: Array[Byte] = java.util.Arrays.copyOfRange(bytes, offset, end)

    /** The TLVs inside a constructed value. */
    def children: List[Tlv] = {
      val out = List.newBuilder[Tlv]
      var p = start
      while (p < end) {
        val t = read(bytes, p, end)
        out += t
        p = t.next
      }
      out.result()
    }
  }

  @throws[IOException]
  def read(bytes: Array[Byte], offset: Int, limit: Int): Tlv = {
    if (offset + 2 > limit) throw new IOException("DER: truncated")
    val tag = bytes(offset) & 0xff
    if ((tag & 0x1f) == 0x1f) throw new IOException("DER: high tag numbers not supported")
    var p = offset + 1
    val first = bytes(p) & 0xff
    p += 1
    val len =
      if (first < 0x80) first
      else {
        val n = first & 0x7f
        if (n == 0 || n > 4) throw new IOException("DER: bad length")
        if (p + n > limit) throw new IOException("DER: truncated")
        var l = 0L
        var i = 0
        while (i < n) {
          l = (l << 8) | (bytes(p) & 0xff)
          p += 1
          i += 1
        }
        if (l > Int.MaxValue) throw new IOException("DER: bad length")
        l.toInt
      }
    if (p + len > limit || len < 0) throw new IOException("DER: truncated")
    Tlv(bytes, offset, tag, p, p + len)
  }

  @throws[IOException]
  def read(bytes: Array[Byte]): Tlv = read(bytes, 0, bytes.length)

  def tlv(tag: Int, content: Array[Byte]): Array[Byte] = {
    val out = new ByteArrayOutputStream(content.length + 6)
    out.write(tag)
    val n = content.length
    if (n < 0x80) out.write(n)
    else if (n < 0x100) { out.write(0x81); out.write(n) }
    else if (n < 0x10000) { out.write(0x82); out.write(n >> 8); out.write(n) }
    else if (n < 0x1000000) {
      out.write(0x83); out.write(n >> 16); out.write(n >> 8); out.write(n)
    } else {
      out.write(0x84); out.write(n >>> 24); out.write(n >> 16); out.write(n >> 8); out.write(n)
    }
    out.write(content, 0, n)
    out.toByteArray
  }

  def concat(parts: Seq[Array[Byte]]): Array[Byte] = {
    val out = new ByteArrayOutputStream()
    parts.foreach(p => out.write(p, 0, p.length))
    out.toByteArray
  }

  /** Dotted text of an OID's content octets. */
  @throws[IOException]
  def oidToString(content: Array[Byte]): String = {
    if (content.isEmpty) throw new IOException("DER: empty OID")
    val sb = new java.lang.StringBuilder
    var value = 0L
    var first = true
    var i = 0
    while (i < content.length) {
      val b = content(i) & 0xff
      value = (value << 7) | (b & 0x7f)
      if ((b & 0x80) == 0) {
        if (first) {
          val a = if (value < 40) 0 else if (value < 80) 1 else 2
          sb.append(a).append('.').append(value - 40 * a)
          first = false
        } else sb.append('.').append(value)
        value = 0
      }
      i += 1
    }
    sb.toString
  }

  /** Content octets of a dotted OID. */
  @throws[IOException]
  def oidFromString(oid: String): Array[Byte] = {
    val parts =
      try oid.split("\\.", -1).map(java.lang.Long.parseLong)
      catch { case _: NumberFormatException => throw new IOException("Invalid OID: " + oid) }
    if (parts.length < 2 || parts(0) > 2 || parts(0) < 0 || (parts(0) < 2 && parts(1) >= 40))
      throw new IOException("Invalid OID: " + oid)
    val out = new ByteArrayOutputStream()
    def base128(v0: Long): Unit = {
      if (v0 < 0) throw new IOException("Invalid OID: " + oid)
      var v = v0
      val tmp = new Array[Byte](10)
      var n = 0
      tmp(n) = (v & 0x7f).toByte
      n += 1
      v >>>= 7
      while (v != 0) {
        tmp(n) = ((v & 0x7f) | 0x80).toByte
        n += 1
        v >>>= 7
      }
      while (n > 0) { n -= 1; out.write(tmp(n)) }
    }
    base128(parts(0) * 40 + parts(1))
    var i = 2
    while (i < parts.length) { base128(parts(i)); i += 1 }
    out.toByteArray
  }

  def oid(dotted: String): Array[Byte] = tlv(OID, oidFromString(dotted))

  def hex(bytes: Array[Byte]): String = {
    val sb = new java.lang.StringBuilder(bytes.length * 2)
    bytes.foreach { b =>
      sb.append(Character.forDigit((b >> 4) & 0xf, 16)).append(Character.forDigit(b & 0xf, 16))
    }
    sb.toString
  }
}
