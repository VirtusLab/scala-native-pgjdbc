/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.{ByteArrayOutputStream, IOException}

import org.postgresql.core.FixedLengthOutputStream

/**
 * Ported from pgjdbc's FixedLengthOutputStreamTest.java.
 */
class FixedLengthOutputStreamTests extends munit.FunSuite:

  private def verifyExpectedOutput(targetStream: ByteArrayOutputStream, expected: Array[Byte]): Unit =
    assertEquals(
      targetStream.toByteArray().toSeq,
      expected.toSeq,
      "Incorrect data written to target stream"
    )

  test("singleByteWrites") {
    val targetStream = new ByteArrayOutputStream()
    val fixedLengthStream = new FixedLengthOutputStream(10, targetStream)
    fixedLengthStream.write(1.toByte)
    assertEquals(fixedLengthStream.remaining(), 9, "Incorrect remaining value")
    fixedLengthStream.write(2.toByte)
    assertEquals(fixedLengthStream.remaining(), 8, "Incorrect remaining value")
    verifyExpectedOutput(targetStream, Array[Byte](1, 2))
  }

  test("multipleByteWrites") {
    val targetStream = new ByteArrayOutputStream()
    val fixedLengthStream = new FixedLengthOutputStream(10, targetStream)
    fixedLengthStream.write(Array[Byte](1, 2, 3, 4))
    assertEquals(fixedLengthStream.remaining(), 6, "Incorrect remaining value")
    fixedLengthStream.write(Array[Byte](5, 6, 7, 8))
    assertEquals(fixedLengthStream.remaining(), 2, "Incorrect remaining value")
    verifyExpectedOutput(targetStream, Array[Byte](1, 2, 3, 4, 5, 6, 7, 8))
  }

  test("singleByteOverLimit") {
    val targetStream = new ByteArrayOutputStream()
    val fixedLengthStream = new FixedLengthOutputStream(10, targetStream)
    val data = Array[Byte](1, 2, 3, 4, 5, 6, 7, 8, 9, 0)
    fixedLengthStream.write(data)
    assertEquals(fixedLengthStream.remaining(), 0, "Incorrect remaining value")
    val e = intercept[IOException] {
      fixedLengthStream.write('a'.toByte)
    }
    assertEquals(e.getMessage(), "Attempt to write more than the specified 10 bytes", "Incorrect exception message")
    assertEquals(fixedLengthStream.remaining(), 0, "Incorrect remaining value after exception")
    verifyExpectedOutput(targetStream, data)
  }

  test("multipleBytesOverLimit") {
    val targetStream = new ByteArrayOutputStream()
    val fixedLengthStream = new FixedLengthOutputStream(10, targetStream)
    val data = Array[Byte](1, 2, 3, 4, 5, 6, 7, 8)
    fixedLengthStream.write(data)
    assertEquals(fixedLengthStream.remaining(), 2)
    val e = intercept[IOException] {
      fixedLengthStream.write(Array[Byte]('a'.toByte, 'b'.toByte, 'c'.toByte, 'd'.toByte))
    }
    assertEquals(e.getMessage(), "Attempt to write more than the specified 10 bytes", "Incorrect exception message")
    assertEquals(fixedLengthStream.remaining(), 2, "Incorrect remaining value after exception")
    verifyExpectedOutput(targetStream, data)
  }

end FixedLengthOutputStreamTests
