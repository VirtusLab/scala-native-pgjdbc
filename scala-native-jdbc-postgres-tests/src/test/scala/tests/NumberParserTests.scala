/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.util.NumberParser

/** Ported from pgjdbc's util/NumberParserTest.java. */
class NumberParserTests extends munit.FunSuite:

  test("getFastLong_normalLongs") {
    val tests = List.newBuilder[Long]
    for base <- Array[Long](0, 42, 65536, -65536, Long.MaxValue) do
      for diff <- -10 to 10 do
        tests += base + diff

    for test <- tests.result() do
      assertGetLongResult(java.lang.Long.toString(test), test)
  }

  test("getFastLong_discardsFractionalPart") {
    assertGetLongResult("234.435", 234)
    assertGetLongResult("-234234.", -234234)
  }

  test("getFastLong_failOnIncorrectStrings") {
    assertGetLongFail("")
    assertGetLongFail("-234.12542.")
    assertGetLongFail(".")
    assertGetLongFail("-.")
    assertGetLongFail(java.lang.Long.toString(Long.MinValue).substring(1))
  }

  private def assertGetLongResult(s: String, expected: Long): Unit =
    try
      assertEquals(
        NumberParser.getFastLong(s.getBytes(), Long.MinValue, Long.MaxValue),
        expected,
        "string \"" + s + "\" parsed well to number " + expected
      )
    catch
      case nfe: NumberFormatException =>
        fail("failed to parse(NumberFormatException) string \"" + s + "\", expected result " + expected)

  private def assertGetLongFail(s: String): Unit =
    try
      val ret = NumberParser.getFastLong(s.getBytes(), Long.MinValue, Long.MaxValue)
      fail("Expected NumberFormatException on parsing \"" + s + "\", but result: " + ret)
    catch
      case nfe: NumberFormatException =>
        // ok
        ()

end NumberParserTests
