/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.util.PGbytea

import java.util.Random

/** Ported from pgjdbc's util/PGbyteaTest.java. */
class PGbyteaTests extends munit.FunSuite:

  private val HEX_DIGITS_U: Array[Byte] =
    Array[Byte]('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'A', 'B', 'C', 'D', 'E', 'F')
  private val HEX_DIGITS_L: Array[Byte] =
    Array[Byte]('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e', 'f')

  test("hexDecode_lower") {
    val data = new Array[Byte](1023)
    new Random(7).nextBytes(data)
    val encoded = hexEncode(data, HEX_DIGITS_L)
    val decoded = PGbytea.toBytes(encoded)
    assert(java.util.Arrays.equals(decoded, data))
  }

  test("hexDecode_upper") {
    val data = new Array[Byte](9513)
    new Random(-8).nextBytes(data)
    val encoded = hexEncode(data, HEX_DIGITS_U)
    val decoded = PGbytea.toBytes(encoded)
    assert(java.util.Arrays.equals(decoded, data))
  }

  private def hexEncode(data: Array[Byte], hexDigits: Array[Byte]): Array[Byte] =
    // the string created will have 2 characters for each byte.
    // and 2 lead characters to indicate hex encoding
    val encoded = new Array[Byte](2 + (data.length << 1))
    encoded(0) = '\\'
    encoded(1) = 'x'
    for i <- data.indices do
      val idx = (i << 1) + 2
      val b = data(i)
      encoded(idx) = hexDigits((b & 0xF0) >>> 4)
      encoded(idx + 1) = hexDigits(b & 0x0F)
    encoded

end PGbyteaTests
