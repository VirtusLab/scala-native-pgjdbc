/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.io.{ByteArrayInputStream, CharArrayReader, IOException, InputStream, InputStreamReader, Reader, StringReader}
import java.nio.charset.MalformedInputException
import java.util.Arrays

/** Ported from pgjdbc's org.postgresql.util.ReaderInputStreamTest.
  *
  * Lives in package org.postgresql.util, as the original does: the ReaderInputStream(Reader, int)
  * constructor is package-private.
  */
class ReaderInputStreamTests extends munit.FunSuite:
  import ReaderInputStreamTests.*

  test("NullReaderTest") {
    intercept[IllegalArgumentException] {
      new ReaderInputStream(null)
    }
  }

  test("cbufTooSmallReaderTest") {
    intercept[IllegalArgumentException] {
      new ReaderInputStream(new StringReader("abc"), 1)
    }
  }

  @throws[IOException]
  private def read(is: InputStream, expected0: Int*): Unit =
    val actual = new Array[Byte](4)
    Arrays.fill(actual, 0x00.toByte)
    val nActual = is.read(actual)
    val actualInts = new Array[Int](4)
    for i <- 0 until actual.length do
      actualInts(i) = actual(i) & 0xff
    if expected0.length > 0 then
      // Ensure "expected" has 4 bytes
      val expected = Arrays.copyOf(expected0.toArray, 4)
      assertEquals(Arrays.toString(actualInts), Arrays.toString(expected))
    else
      assertEquals(nActual, -1, "should be end-of-stream")
      is.close()

  test("SimpleTest") {
    val chars = Array('a', 'b', 'c')
    val reader: Reader = new CharArrayReader(chars)
    val is: InputStream = new ReaderInputStream(reader)
    read(is, 0x61, 0x62, 0x63)
    read(is)
  }

  test("inputSmallerThanCbufsizeTest") {
    val chars = Array('a')
    val reader: Reader = new CharArrayReader(chars)
    val is: InputStream = new ReaderInputStream(reader, 2)
    read(is, 0x61)
    read(is)
  }

  test("tooManyReadsTest") {
    val chars = Array('a')
    val reader: Reader = new CharArrayReader(chars)
    val is: InputStream = new ReaderInputStream(reader, 2)
    read(is, 0x61)
    assertEquals(is.read(), -1, "should be end-of-stream")
    assertEquals(is.read(), -1, "should be end-of-stream")
    assertEquals(is.read(), -1, "should be end-of-stream")
    is.close()
  }

  test("surrogatePairSpansCharBufBoundaryTest") {
    val chars = Array('a', LEADING_SURROGATE, TRAILING_SURROGATE)
    val reader: Reader = new CharArrayReader(chars)
    val is: InputStream = new ReaderInputStream(reader, 2)
    read(is, 0x61, 0xF0, 0xA0, 0x9C)
    read(is, 0x8E)
    read(is)
  }

  test("invalidInputTest") {
    intercept[MalformedInputException] {
      val chars = Array('a', LEADING_SURROGATE, LEADING_SURROGATE)
      val reader: Reader = new CharArrayReader(chars)
      val is: InputStream = new ReaderInputStream(reader, 2)
      read(is)
    }
  }

  test("unmatchedLeadingSurrogateInputTest") {
    intercept[MalformedInputException] {
      val chars = Array(LEADING_SURROGATE)
      val reader: Reader = new CharArrayReader(chars)
      val is: InputStream = new ReaderInputStream(reader, 2)
      read(is, 0x00)
    }
  }

  test("unmatchedTrailingSurrogateInputTest") {
    intercept[MalformedInputException] {
      val chars = Array(TRAILING_SURROGATE)
      val reader: Reader = new CharArrayReader(chars)
      val is: InputStream = new ReaderInputStream(reader, 2)
      read(is)
    }
  }

  test("nullArrayReadTest") {
    intercept[NullPointerException] {
      val reader: Reader = new StringReader("abc")
      val is: InputStream = new ReaderInputStream(reader)
      is.read(null, 0, 4)
    }
  }

  test("invalidOffsetArrayReadTest") {
    intercept[IndexOutOfBoundsException] {
      val reader: Reader = new StringReader("abc")
      val is: InputStream = new ReaderInputStream(reader)
      val bytes = new Array[Byte](4)
      is.read(bytes, 5, 4)
    }
  }

  test("negativeOffsetArrayReadTest") {
    intercept[IndexOutOfBoundsException] {
      val reader: Reader = new StringReader("abc")
      val is: InputStream = new ReaderInputStream(reader)
      val bytes = new Array[Byte](4)
      is.read(bytes, -1, 4)
    }
  }

  test("invalidLengthArrayReadTest") {
    intercept[IndexOutOfBoundsException] {
      val reader: Reader = new StringReader("abc")
      val is: InputStream = new ReaderInputStream(reader)
      val bytes = new Array[Byte](4)
      is.read(bytes, 1, 4)
    }
  }

  test("negativeLengthArrayReadTest") {
    intercept[IndexOutOfBoundsException] {
      val reader: Reader = new StringReader("abc")
      val is: InputStream = new ReaderInputStream(reader)
      val bytes = new Array[Byte](4)
      is.read(bytes, 1, -2)
    }
  }

  test("zeroLengthArrayReadTest") {
    val reader: Reader = new StringReader("abc")
    val is: InputStream = new ReaderInputStream(reader)
    val bytes = new Array[Byte](4)
    assertEquals(is.read(bytes, 1, 0), 0, "requested 0 byte read")
  }

  test("singleCharArrayReadTest") {
    val reader: Reader = new SingleCharPerReadReader(LEADING_SURROGATE, TRAILING_SURROGATE)
    val is: InputStream = new ReaderInputStream(reader)
    read(is, 0xF0, 0xA0, 0x9C, 0x8E)
    read(is)
  }

  test("malformedSingleCharArrayReadTest") {
    intercept[MalformedInputException] {
      val reader: Reader = new SingleCharPerReadReader(LEADING_SURROGATE, LEADING_SURROGATE)
      val is: InputStream = new ReaderInputStream(reader)
      read(is, 0xF0, 0xA0, 0x9C, 0x8E)
    }
  }

  test("readsEqualToBlockSizeTest") {
    val blockSize = 8 * 1024
    val dataSize = blockSize + 57
    val data = new Array[Byte](dataSize)
    val buffer = new Array[Byte](blockSize)

    val isr = new InputStreamReader(new ByteArrayInputStream(data), "UTF-8")
    val r = new ReaderInputStream(isr, blockSize)

    var total = 0

    total += r.read(buffer, 0, blockSize)
    total += r.read(buffer, 0, blockSize)

    assertEquals(total, dataSize, "Data not read completely: missing " + (dataSize - total) + " bytes")
  }

object ReaderInputStreamTests:
  // 132878 = U+2070E - chosen because it is the first supplementary character
  // in the International Ideographic Core (IICore)
  // see http://www.i18nguy.com/unicode/supplementary-test.html for further explanation

  // Character.highSurrogate(132878) = 0xd841
  private val LEADING_SURROGATE: Char = 0xd841.toChar

  // Character.lowSurrogate(132878) = 0xdf0e
  private val TRAILING_SURROGATE: Char = 0xdf0e.toChar

  private class SingleCharPerReadReader(data: Char*) extends Reader:
    private var i = 0

    @throws[IOException]
    override def read(cbuf: Array[Char], off: Int, len: Int): Int =
      if i < data.length then
        cbuf(off) = data(i)
        i += 1
        1
      else -1

    @throws[IOException]
    override def close(): Unit = ()
