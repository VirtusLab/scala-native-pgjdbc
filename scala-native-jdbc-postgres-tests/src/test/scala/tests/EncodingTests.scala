/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.core.Encoding

import java.io.ByteArrayInputStream
import java.util.Locale

class EncodingTests extends munit.FunSuite:

  test("creation - UTF8 encoding name starts with UTF") {
    val encoding = Encoding.getDatabaseEncoding("UTF8")
    assertEquals("UTF", encoding.name().substring(0, 3).toUpperCase(Locale.US))
  }

  test("creation - SQL_ASCII encoding name contains ASCII") {
    val encoding = Encoding.getDatabaseEncoding("SQL_ASCII")
    assert(encoding.name().toUpperCase(Locale.US).contains("ASCII"))
  }

  test("creation - unknown encoding falls back to default") {
    assertEquals(
      Encoding.defaultEncoding(),
      Encoding.getDatabaseEncoding("UNKNOWN")
    )
  }

  test("transformations - decode bytes to string") {
    val encoding = Encoding.getDatabaseEncoding("UTF8")
    assertEquals("ab", encoding.decode(Array[Byte](97, 98)))
  }

  test("transformations - encode string to bytes length") {
    val encoding = Encoding.getDatabaseEncoding("UTF8")
    assertEquals(2, encoding.encode("ab").length)
  }

  test("transformations - encode 'a' first byte") {
    val encoding = Encoding.getDatabaseEncoding("UTF8")
    assertEquals(97.toByte, encoding.encode("a")(0))
  }

  test("transformations - encode 'b' first byte") {
    val encoding = Encoding.getDatabaseEncoding("UTF8")
    assertEquals(98.toByte, encoding.encode("b")(0))
  }

  test("transformations - default encoding encode matches getBytes") {
    val encoding = Encoding.defaultEncoding()
    assertEquals("a".getBytes()(0), encoding.encode("a")(0))
  }

  test("transformations - default encoding decode matches String constructor") {
    val encoding = Encoding.defaultEncoding()
    assertEquals(new String(Array[Byte](97)), encoding.decode(Array[Byte](97)))
  }

  test("reader - SQL_ASCII decoding reader reads bytes correctly") {
    val encoding = Encoding.getDatabaseEncoding("SQL_ASCII")
    val stream = new ByteArrayInputStream(Array[Byte](97, 98))
    val reader = encoding.getDecodingReader(stream)
    assertEquals(97, reader.read())
    assertEquals(98, reader.read())
    assertEquals(-1, reader.read())
  }

class UTF8EncodingTests extends munit.FunSuite:
  private val STEP = 8 * 1024

  private def testStrings: Seq[String] =
    val strings = collection.mutable.ArrayBuffer.empty[String]
    val reallyLongString = new StringBuilder(1024 * 1024)
    for i <- 0 until 185000 do reallyLongString.append(i)

    strings += "short simple"
    strings += "longer but still not really all that long"
    strings += reallyLongString.toString()
    strings += reallyLongString.append('\u03C0').toString()
    strings += reallyLongString.delete((32 * 1024) + 5, reallyLongString.capacity - 1).toString()
    strings += reallyLongString.append('\u00DC').toString()
    strings += reallyLongString.delete((16 * 1024) + 5, reallyLongString.capacity - 1).toString()
    strings += reallyLongString.append('\u00DD').toString()
    strings += "e\u00E4t \u03A3 \u03C0 \u798F, it is good"

    var i = 1
    while i < 0xd800 do
      val count = if (i + STEP) > 0xd800 then 0xd800 - i else STEP
      val testChars = new Array[Char](count)
      for j <- 0 until count do testChars(j) = (i + j).toChar
      strings += new String(testChars)
      i += STEP

    i = 0xe000
    while i < 0x10000 do
      val count = if (i + STEP) > 0x10000 then 0x10000 - i else STEP
      val testChars = new Array[Char](count)
      for j <- 0 until count do testChars(j) = (i + j).toChar
      strings += new String(testChars)
      i += STEP

    i = 0x10000
    while i < 0x110000 do
      val count = if (i + STEP) > 0x110000 then 0x110000 - i else STEP
      val testChars = new Array[Char](count * 2)
      for j <- 0 until count do
        testChars(j * 2) = (0xd800 + ((i + j - 0x10000) >> 10)).toChar
        testChars(j * 2 + 1) = (0xdc00 + ((i + j - 0x10000) & 0x3ff)).toChar
      strings += new String(testChars)
      i += STEP

    strings.toSeq

  private val encoding = Encoding.getDatabaseEncoding("UNICODE")

  for (str, idx) <- testStrings.zipWithIndex do
    val label =
      if str.length > 100 then s"string #$idx (${str.length} chars)"
      else s"string #$idx: ${str.take(40)}"
    test(s"UTF8 encode/decode roundtrip - $label") {
      val encoded = encoding.encode(str)
      assertEquals(str, encoding.decode(encoded))
    }
