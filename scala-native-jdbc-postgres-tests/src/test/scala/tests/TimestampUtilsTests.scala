/*
 * Copyright (c) 2019, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.time.LocalTime
import java.time.OffsetTime
import java.util.TimeZone

import org.postgresql.jdbc.TimestampUtils
import org.postgresql.util.ByteConverter

/** Ported from pgjdbc's TimestampUtilsTest.java. */
class TimestampUtilsTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private var timestampUtils: TimestampUtils = _

  override def beforeEach(context: BeforeEach): Unit =
    timestampUtils = new TimestampUtils(false, () => TimeZone.getDefault)

  // --- toStringOfLocalTime ---

  test("toStringOfLocalTime") {
    assertToStringOfLocalTime("00:00:00")
    assertToStringOfLocalTime("00:00:00.1")
    assertToStringOfLocalTime("00:00:00.12")
    assertToStringOfLocalTime("00:00:00.123")
    assertToStringOfLocalTime("00:00:00.1234")
    assertToStringOfLocalTime("00:00:00.12345")
    assertToStringOfLocalTime("00:00:00.123456")

    assertToStringOfLocalTime("00:00:00.999999")
    assertToStringOfLocalTime("00:00:00.999999", "00:00:00.999999499", "499 NanoSeconds round down")
    assertToStringOfLocalTime("00:00:01", "00:00:00.999999500", "500 NanoSeconds round up")

    assertToStringOfLocalTime("23:59:59")

    assertToStringOfLocalTime("23:59:59.999999")
    assertToStringOfLocalTime("23:59:59.999999", "23:59:59.999999499", "499 NanoSeconds round down")
    assertToStringOfLocalTime("24:00:00", "23:59:59.999999500", "500 NanoSeconds round up")
    assertToStringOfLocalTime("24:00:00", "23:59:59.999999999", "999 NanoSeconds round up")
  }

  private def assertToStringOfLocalTime(inputTime: String): Unit =
    assertToStringOfLocalTime(inputTime, inputTime, null)

  private def assertToStringOfLocalTime(expectedOutput: String, inputTime: String, message: String): Unit =
    val clue = "timestampUtils.toString(LocalTime.parse(" + inputTime + "))" +
      (if message == null then ": " + message else "")
    assertEquals(
      timestampUtils.toString(LocalTime.parse(inputTime)),
      expectedOutput,
      clue
    )

  // --- toLocalTime ---

  test("toLocalTime") {
    assertToLocalTime("00:00:00")

    assertToLocalTime("00:00:00.1")
    assertToLocalTime("00:00:00.12")
    assertToLocalTime("00:00:00.123")
    assertToLocalTime("00:00:00.1234")
    assertToLocalTime("00:00:00.12345")
    assertToLocalTime("00:00:00.123456")
    assertToLocalTime("00:00:00.999999")

    assertToLocalTime("23:59:59")
    assertToLocalTime("23:59:59.999999")   // 0 NanoSeconds
    assertToLocalTime("23:59:59.9999999")  // 900 NanoSeconds
    assertToLocalTime("23:59:59.99999999") // 990 NanoSeconds
    assertToLocalTime("23:59:59.999999998") // 998 NanoSeconds
    assertToLocalTime(LocalTime.MAX.toString(), "24:00:00", "LocalTime can't represent 24:00:00")
  }

  private def assertToLocalTime(inputTime: String): Unit =
    assertToLocalTime(inputTime, inputTime, null)

  private def assertToLocalTime(expectedOutput: String, inputTime: String, message: String): Unit =
    val clue = "timestampUtils.toLocalTime(" + inputTime + ")" +
      (if message == null then ": " + message else "")
    assertEquals(
      timestampUtils.toLocalTime(inputTime),
      LocalTime.parse(expectedOutput),
      clue
    )

  // --- toLocalTimeBin ---

  test("toLocalTimeBin") {
    assertToLocalTimeBin("00:00:00", 0L)

    assertToLocalTimeBin("00:00:00.1", 100_000L)
    assertToLocalTimeBin("00:00:00.12", 120_000L)
    assertToLocalTimeBin("00:00:00.123", 123_000L)
    assertToLocalTimeBin("00:00:00.1234", 123_400L)
    assertToLocalTimeBin("00:00:00.12345", 123_450L)
    assertToLocalTimeBin("00:00:00.123456", 123_456L)
    assertToLocalTimeBin("00:00:00.999999", 999_999L)

    assertToLocalTimeBin("23:59:59", 86_399_000_000L)
    assertToLocalTimeBin("23:59:59.999999", 86_399_999_999L)
    assertToLocalTimeBin(LocalTime.MAX.toString(), 86_400_000_000L, "LocalTime can't represent 24:00:00")
  }

  private def assertToLocalTimeBin(expectedOutput: String, inputMicros: Long): Unit =
    assertToLocalTimeBin(expectedOutput, inputMicros, null)

  private def assertToLocalTimeBin(expectedOutput: String, inputMicros: Long, message: String): Unit =
    val bytes = scala.Array.ofDim[Byte](8)
    ByteConverter.int8(bytes, 0, inputMicros)
    val clue = "timestampUtils.toLocalTimeBin(" + inputMicros + ")" +
      (if message == null then ": " + message else "")
    assertEquals(
      timestampUtils.toLocalTimeBin(bytes),
      LocalTime.parse(expectedOutput),
      clue
    )

  // --- toStringOfOffsetTime ---

  test("toStringOfOffsetTime") {
    assertToStringOfOffsetTime("00:00:00+00", "00:00:00+00:00")
    assertToStringOfOffsetTime("00:00:00.1+01", "00:00:00.1+01:00")
    assertToStringOfOffsetTime("00:00:00.12+12", "00:00:00.12+12:00")
    assertToStringOfOffsetTime("00:00:00.123-01", "00:00:00.123-01:00")
    assertToStringOfOffsetTime("00:00:00.1234-02", "00:00:00.1234-02:00")
    assertToStringOfOffsetTime("00:00:00.12345-12", "00:00:00.12345-12:00")
    assertToStringOfOffsetTime("00:00:00.123456+01:30", "00:00:00.123456+01:30")
    assertToStringOfOffsetTime("00:00:00.123456-12:34", "00:00:00.123456-12:34")

    assertToStringOfOffsetTime("23:59:59+01", "23:59:59+01:00")

    assertToStringOfOffsetTime("23:59:59.999999+01", "23:59:59.999999+01:00")
    assertToStringOfOffsetTime("23:59:59.999999+01", "23:59:59.999999499+01:00") // 499 NanoSeconds
    assertToStringOfOffsetTime("24:00:00+01", "23:59:59.999999500+01:00") // 500 NanoSeconds
    assertToStringOfOffsetTime("24:00:00+01", "23:59:59.999999999+01:00") // 999 NanoSeconds
  }

  private def assertToStringOfOffsetTime(expectedOutput: String, inputTime: String): Unit =
    val clue = "timestampUtils.toString(OffsetTime.parse(" + inputTime + "))"
    assertEquals(
      timestampUtils.toString(OffsetTime.parse(inputTime)),
      expectedOutput,
      clue
    )

  // --- toOffsetTime ---

  test("toOffsetTime") {
    assertToOffsetTime("00:00:00+00:00", "00:00:00+00")
    assertToOffsetTime("00:00:00.1+01:00", "00:00:00.1+01")
    assertToOffsetTime("00:00:00.12+12:00", "00:00:00.12+12")
    assertToOffsetTime("00:00:00.123-01:00", "00:00:00.123-01")
    assertToOffsetTime("00:00:00.1234-02:00", "00:00:00.1234-02")
    assertToOffsetTime("00:00:00.12345-12:00", "00:00:00.12345-12")
    assertToOffsetTime("00:00:00.123456+01:30", "00:00:00.123456+01:30")
    assertToOffsetTime("00:00:00.123456-12:34", "00:00:00.123456-12:34")

    assertToOffsetTime("23:59:59.999999+01:00", "23:59:59.999999+01")  // 0 NanoSeconds
    assertToOffsetTime("23:59:59.9999999+01:00", "23:59:59.9999999+01") // 900 NanoSeconds
    assertToOffsetTime("23:59:59.99999999+01:00", "23:59:59.99999999+01") // 990 NanoSeconds
    assertToOffsetTime("23:59:59.999999998+01:00", "23:59:59.999999998+01") // 998 NanoSeconds
    assertToOffsetTime(OffsetTime.MAX.toString(), "24:00:00+01")
  }

  private def assertToOffsetTime(expectedOutput: String, inputTime: String): Unit =
    val clue = "timestampUtils.toOffsetTime(" + inputTime + ")"
    assertEquals(
      timestampUtils.toOffsetTime(inputTime),
      OffsetTime.parse(expectedOutput),
      clue
    )
