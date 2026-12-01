/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

/** Ported from pgjdbc's core/CommandCompleteParserTest.java.
  *
  * Lives in package org.postgresql.core (like pgjdbc's test) because CommandCompleteParser.set is
  * package-private.
  */
class CommandCompleteParserTests extends munit.FunSuite:

  private val data: List[(String, Long, Long)] = List(
    ("SELECT 0", 0L, 0L),
    ("SELECT -42", 0L, 0L),
    ("SELECT", 0L, 0L),
    ("", 0L, 0L),
    ("A", 0L, 0L),
    ("SELECT 42", 0L, 42L),
    ("UPDATE 43 42", 43L, 42L),
    ("UPDATE 43 " + Long.MaxValue, 43L, Long.MaxValue),
    ("UPDATE " + Long.MaxValue + " " + Long.MaxValue, Long.MaxValue, Long.MaxValue),
    ("UPDATE " + (Long.MaxValue / 10) + " " + (Long.MaxValue / 10), Long.MaxValue / 10, Long.MaxValue / 10),
    ("UPDATE " + (Long.MaxValue / 100) + " " + (Long.MaxValue / 100), Long.MaxValue / 100, Long.MaxValue / 100),
    ("CREATE TABLE " + (Long.MaxValue / 100) + " " + (Long.MaxValue / 100), Long.MaxValue / 100,
      Long.MaxValue / 100),
    ("CREATE TABLE", 0L, 0L),
    ("CREATE OR DROP OR DELETE TABLE 42", 0L, 42L),
    ("CALL", 0L, -1L),
  )

  for (input, oid, rows) <- data do
    test(s"run[$input, $oid, $rows]") {
      val expected = new CommandCompleteParser()
      val actual = new CommandCompleteParser()
      expected.set(oid, rows)
      actual.parse(input)
      assertEquals(actual, expected, input)
    }

end CommandCompleteParserTests
