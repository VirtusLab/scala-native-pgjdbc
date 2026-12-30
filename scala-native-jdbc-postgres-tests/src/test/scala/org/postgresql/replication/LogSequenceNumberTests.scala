/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication


/** Ported from pgjdbc's replication/LogSequenceNumberTest.java. */
class LogSequenceNumberTests extends munit.FunSuite {
  test("notNullWhenCreateFromStr") {
    val result = LogSequenceNumber.valueOf("0/15D68C50")
    assert(result != null)
  }

  test("parseNotValidLSNStr") {
    val result = LogSequenceNumber.valueOf("15D68C55")
    assertEquals(result, LogSequenceNumber.INVALID_LSN)
  }

  test("parseLSNFromStringAndConvertToLong") {
    val result = LogSequenceNumber.valueOf("16/3002D50")
    assertEquals(result.asLong(), 94539623760L, "64-bit number use in replication protocol, "
            + "that why we should can convert string represent LSN to long")
  }

  test("convertNumericLSNToString") {
    val result = LogSequenceNumber.valueOf(94539623760L)

    assertEquals(result.asString(), "16/3002D50", "64-bit number use in replication protocol, "
            + "but more readable standard format use in logs where each 8-bit print in hex form via slash")
  }

  test("convertNumericLSNToString_2") {
    val result = LogSequenceNumber.valueOf(366383352L)

    assertEquals(result.asString(), "0/15D690F8", "64-bit number use in replication protocol, "
            + "but more readable standard format use in logs where each 8-bit print in hex form via slash")
  }

  test("equalLSN") {
    val first = LogSequenceNumber.valueOf("0/15D690F8")
    val second = LogSequenceNumber.valueOf("0/15D690F8")

    assertEquals(first, second)
  }

  test("equalLSNCreateByDifferentWay") {
    val first = LogSequenceNumber.valueOf("0/15D690F8")
    val second = LogSequenceNumber.valueOf(366383352L)

    assertEquals(first, second, "LSN creates as 64-bit number and as string where each 8-bit print in hex form "
            + "via slash represent same position in WAL should be equals")
  }

  test("notEqualLSN") {
    val first = LogSequenceNumber.valueOf("0/15D690F8")
    val second = LogSequenceNumber.valueOf("0/15D68C50")

    assertNotEquals(first, second)
  }

  test("differentLSNHaveDifferentHash") {
    val first = LogSequenceNumber.valueOf("0/15D690F8")
    val second = LogSequenceNumber.valueOf("0/15D68C50")

    assertNotEquals(first.hashCode(), second.hashCode())
  }

  test("sameLSNHaveSameHash") {
    val first = LogSequenceNumber.valueOf("0/15D690F8")
    val second = LogSequenceNumber.valueOf("0/15D690F8")

    assertEquals(first.hashCode(), second.hashCode())
  }

  test("compareToSameValue") {
    val first = LogSequenceNumber.valueOf("0/15D690F8")
    val second = LogSequenceNumber.valueOf("0/15D690F8")

    assertEquals(first.compareTo(second), 0)
    assertEquals(second.compareTo(first), 0)
  }

  test("compareToPositiveValues") {
    val first = LogSequenceNumber.valueOf(1234)
    val second = LogSequenceNumber.valueOf(4321)

    assertEquals(first.compareTo(second), -1)
    assertEquals(second.compareTo(first), 1)
  }

  test("compareToNegativeValues") {
    val first = LogSequenceNumber.valueOf(0x8000000000000000L)
    val second = LogSequenceNumber.valueOf(0x8000000000000001L)

    assertEquals(first.compareTo(second), -1)
    assertEquals(second.compareTo(first), 1)
  }

  test("compareToMixedSign") {
    val first = LogSequenceNumber.valueOf(1)
    val second = LogSequenceNumber.valueOf(0x8000000000000001L)

    assertEquals(first.compareTo(second), -1)
    assertEquals(second.compareTo(first), 1)
  }

  test("compareToWithInvalid") {
    val first = LogSequenceNumber.INVALID_LSN
    val second = LogSequenceNumber.valueOf(1)

    assertEquals(first.compareTo(second), -1)
    assertEquals(second.compareTo(first), 1)
  }
}
