/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import java.io._
import java.nio.charset.{Charset, StandardCharsets}
import java.util.HashMap
import java.util.logging.{Level, Logger}

class Encoding protected (
    private val encoding: Charset,
    private val fastASCIINumbers: Boolean
) {
  if (encoding == null) {
    throw new NullPointerException("Null encoding charset not supported")
  }
  if (Encoding.LOGGER.isLoggable(Level.FINEST)) {
    Encoding.LOGGER.log(
      Level.FINEST,
      "Creating new Encoding {0} with fastASCIINumbers {1}",
      Array[Object](encoding, java.lang.Boolean.valueOf(fastASCIINumbers))
    )
  }

  protected def this(encoding: Charset) =
    this(encoding, Encoding.testAsciiNumbers(encoding))

  private def this() =
    this(Charset.defaultCharset())

  def hasAsciiNumbers(): Boolean = fastASCIINumbers

  def name(): String = encoding.name()

  @throws[IOException]
  def encode(s: String): Array[Byte] =
    if (s == null) null
    else s.getBytes(encoding)

  @throws[IOException]
  def decodeCanonicalized(
      encodedString: Array[Byte],
      offset: Int,
      length: Int
  ): String = {
    if (length == 0) return ""
    if (fastASCIINumbers)
      Encoding.INTERNER.getString(encodedString, offset, length, this)
    else decode(encodedString, offset, length)
  }

  @throws[IOException]
  def decodeCanonicalizedIfPresent(
      encodedString: Array[Byte],
      offset: Int,
      length: Int
  ): String = {
    if (length == 0) return ""
    if (fastASCIINumbers)
      Encoding.INTERNER.getStringIfPresent(encodedString, offset, length, this)
    else decode(encodedString, offset, length)
  }

  @throws[IOException]
  def decodeCanonicalized(encodedString: Array[Byte]): String =
    decodeCanonicalized(encodedString, 0, encodedString.length)

  @throws[IOException]
  def decode(encodedString: Array[Byte], offset: Int, length: Int): String =
    new String(encodedString, offset, length, encoding)

  @throws[IOException]
  def decode(encodedString: Array[Byte]): String =
    decode(encodedString, 0, encodedString.length)

  @throws[IOException]
  def getDecodingReader(in: InputStream): Reader =
    new InputStreamReader(in, encoding)

  @throws[IOException]
  def getEncodingWriter(out: OutputStream): Writer =
    new OutputStreamWriter(out, encoding)

  override def toString: String = encoding.name()
}

object Encoding {
  private val LOGGER = Logger.getLogger(classOf[Encoding].getName)

  private val DEFAULT_ENCODING = new Encoding()
  private val UTF8_ENCODING = new Encoding(StandardCharsets.UTF_8, true)

  private val encodings: HashMap[String, Array[String]] = {
    val m = new HashMap[String, Array[String]]()
    m.put("SQL_ASCII", Array("ASCII", "US-ASCII"))
    m.put("UNICODE", Array("UTF-8", "UTF8"))
    m.put("UTF8", Array("UTF-8", "UTF8"))
    m.put("LATIN1", Array("ISO8859_1"))
    m.put("LATIN2", Array("ISO8859_2"))
    m.put("LATIN3", Array("ISO8859_3"))
    m.put("LATIN4", Array("ISO8859_4"))
    m.put("ISO_8859_5", Array("ISO8859_5"))
    m.put("ISO_8859_6", Array("ISO8859_6"))
    m.put("ISO_8859_7", Array("ISO8859_7"))
    m.put("ISO_8859_8", Array("ISO8859_8"))
    m.put("LATIN5", Array("ISO8859_9"))
    m.put("LATIN7", Array("ISO8859_13"))
    m.put("LATIN9", Array("ISO8859_15_FDIS"))
    m.put("EUC_JP", Array("EUC_JP"))
    m.put("EUC_CN", Array("EUC_CN"))
    m.put("EUC_KR", Array("EUC_KR"))
    m.put("JOHAB", Array("Johab"))
    m.put("EUC_TW", Array("EUC_TW"))
    m.put("SJIS", Array("MS932", "SJIS"))
    m.put("BIG5", Array("Big5", "MS950", "Cp950"))
    m.put("GBK", Array("GBK", "MS936"))
    m.put("UHC", Array("MS949", "Cp949", "Cp949C"))
    m.put("TCVN", Array("Cp1258"))
    m.put("WIN1256", Array("Cp1256"))
    m.put("WIN1250", Array("Cp1250"))
    m.put("WIN874", Array("MS874", "Cp874"))
    m.put("WIN", Array("Cp1251"))
    m.put("ALT", Array("Cp866"))
    m.put("KOI8", Array("KOI8_U", "KOI8_R"))
    m.put("UNKNOWN", Array.empty[String])
    m.put("MULE_INTERNAL", Array.empty[String])
    m.put("LATIN6", Array.empty[String])
    m.put("LATIN8", Array.empty[String])
    m.put("LATIN10", Array.empty[String])
    m
  }

  private[core] val INTERNER: AsciiStringInterner = new AsciiStringInterner()

  def getJVMEncoding(jvmEncoding: String): Encoding = {
    if ("UTF-8" == jvmEncoding) return UTF8_ENCODING
    if (Charset.isSupported(jvmEncoding))
      return new Encoding(Charset.forName(jvmEncoding))
    DEFAULT_ENCODING
  }

  def getDatabaseEncoding(databaseEncoding: String): Encoding = {
    if ("UTF8" == databaseEncoding || "UNICODE" == databaseEncoding)
      return UTF8_ENCODING

    val candidates = encodings.get(databaseEncoding)
    if (candidates != null) {
      var i = 0
      while (i < candidates.length) {
        val candidate = candidates(i)
        LOGGER.log(Level.FINEST, "Search encoding candidate {0}", candidate)
        if (Charset.isSupported(candidate))
          return new Encoding(Charset.forName(candidate))
        i += 1
      }
    }

    if (Charset.isSupported(databaseEncoding))
      return new Encoding(Charset.forName(databaseEncoding))

    LOGGER.log(
      Level.FINEST,
      "{0} encoding not found, returning default encoding",
      databaseEncoding
    )
    DEFAULT_ENCODING
  }

  def canonicalize(string: String): Unit =
    INTERNER.putString(string)

  def defaultEncoding(): Encoding = DEFAULT_ENCODING

  private def testAsciiNumbers(encoding: Charset): Boolean = {
    val test = "-0123456789"
    val bytes = test.getBytes(encoding)
    val res = new String(bytes, StandardCharsets.US_ASCII)
    test == res
  }
}
