/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.core.{NativeQuery, Parser, SqlCommandType}

/** Ported from pgjdbc's SqlCommandParseTest.java. */
class SqlCommandParseTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  case class TestCase(expectedType: SqlCommandType, sql: String)

  val testCases: List[TestCase] = List(
    TestCase(SqlCommandType.INSERT, "insert/**/ into table(select) values(1)"),
    TestCase(SqlCommandType.SELECT, "select'abc'/**/ as insert"),
    TestCase(SqlCommandType.INSERT, "INSERT/*fool /*nest comments -- parser*/*/ INTO genkeys (b,c) VALUES ('a', 2), ('b', 4) SELECT"),
    TestCase(SqlCommandType.INSERT, "with update as (update foo set (a=?,b=?,c=?)) insert into table(select) values(1)"),
    TestCase(SqlCommandType.INSERT, "with update as (update foo set (a=?,b=?,c=?)) insert into table(select) select * from update"),
    TestCase(SqlCommandType.INSERT, "with update as (update foo set (a=?,b=?,c=?)) insert/**/ into table(select) values(1)"),
    TestCase(SqlCommandType.INSERT, "with update as (update foo set (a=?,b=?,c=?)) insert /**/ into table(select) values(1)"),
    TestCase(SqlCommandType.SELECT, "with update as (update foo set (a=?,b=?,c=?)) insert --\nas () select 1"),
    TestCase(SqlCommandType.SELECT, "with update as (update foo set (a=?,b=?,c=?)) insert --\n/* dfhg \n*/\nas () select 1"),
    TestCase(SqlCommandType.SELECT, "WITH x as (INSERT INTO genkeys(a,b,c) VALUES (1, 'a', 2) returning  returning a, b) select * from x"),
    TestCase(SqlCommandType.WITH, "with update as (update foo set (a=?,b=?,c=?)) copy from stdin"),
  )

  testCases.foreach { tc =>
    test(s"parse - ${tc.sql.take(60)}") {
      val queries = Parser.parseJdbcSql(tc.sql, true, true, false, true, true)
      val query = queries.get(0)
      assertEquals(query.command.getType(), tc.expectedType, tc.sql)
    }
  }

end SqlCommandParseTests
