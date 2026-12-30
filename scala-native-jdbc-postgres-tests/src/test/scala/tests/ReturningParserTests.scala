/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.core.{NativeQuery, Parser}

/** Ported from pgjdbc's core/ReturningParserTest.java. */
class ReturningParserTests extends munit.FunSuite:

  private def data: List[(String, String, String, String)] =
    val ids = List.newBuilder[(String, String, String, String)]

    val delimiters = Array("", "_", "3", "*", " ")

    for columnName <- Array("returning", "returningreturning") do
      for prefix <- delimiters do
        for suffix <- delimiters do
          for returning <- Array("returning", "returningreturning") do
            ids += ((columnName, returning, prefix, suffix))
    ids.result()

  for (columnName, returning, prefix, suffix) <- data do
    test(s"columnName=$prefix $columnName $suffix, returning=$prefix $returning $suffix") {
      val query =
        "insert into\"prep\"(a, " + prefix + columnName + suffix + ")values(1,2)" + prefix +
          returning + suffix
      val qry: java.util.List[NativeQuery] = Parser.parseJdbcSql(query, true, true, true, true, true)
      val returningKeywordPresent = qry.get(0).command.isReturningKeywordPresent()

      val expectedReturning = "returning".equalsIgnoreCase(returning) &&
        (prefix.isEmpty() || !Character.isJavaIdentifierStart(prefix.charAt(0))) &&
        (suffix.isEmpty() || !Character.isJavaIdentifierPart(suffix.charAt(0)))
      if expectedReturning != returningKeywordPresent then
        assertEquals(returningKeywordPresent, expectedReturning, "Wrong <returning_clause> detected in SQL " + query)
    }

end ReturningParserTests
