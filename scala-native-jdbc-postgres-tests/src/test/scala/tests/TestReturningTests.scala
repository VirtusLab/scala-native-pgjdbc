/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, PreparedStatement, ResultSet, SQLException}
import java.util.Properties
import org.postgresql.PGProperty

/** Ported from pgjdbc's TestReturningTest.java. */
class TestReturningTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  enum ColumnsReturned(val columns: Array[String]):
    case Id extends ColumnsReturned(Array("Id"))
    case id extends ColumnsReturned(Array("id"))
    case ID extends ColumnsReturned(Array("*"))
    case QUOTED extends ColumnsReturned(Array("\"Id\""))
    case NO extends ColumnsReturned(Array.empty)

    def columnsReturned: Int =
      if columns.length == 1 && columns(0).charAt(0) == '*' then 100500
      else columns.length

    def getColumnNames: Array[String] =
      if columnsReturned == 0 then Array.empty
      else columns

  val quoteReturningOptions: List[String] = List("true", "false")

  private def mkFixture(quoteReturning: String): FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val props = new Properties()
      PGProperty.QUOTE_RETURNING_IDENTIFIERS.set(props, quoteReturning)
      val c = TestUtil.openDB(props)
      TestUtil.createTempTable(c, "genkeys", "\"Id\" serial, b varchar(5), c int")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "genkeys")
      c.close()
  )

  private def testGeneratedKeys(conn: Connection, sql: String, columnNames: Array[String], exceptionExpected: Boolean): Unit =
    try
      val stmt = conn.prepareStatement(sql, columnNames)
      try
        stmt.execute()
        val rs = stmt.getGeneratedKeys()
        assert(rs != null)
        assert(rs.next())
        assertEquals(rs.getInt(1), 1)
      finally
        stmt.close()
    catch
      case e: SQLException =>
        if !exceptionExpected then
          fail(s"error getting column names: ${e.getMessage()}")

  for qr <- quoteReturningOptions do
    val fix = mkFixture(qr)

    fix.test(s"testMixedCase - quoteReturning=$qr") { con =>
      val insertSql = "INSERT INTO genkeys (b,c) VALUES ('hello', 1)"

      testGeneratedKeys(con, insertSql, Array("Id"), "false".equals(qr))
      testGeneratedKeys(con, insertSql, Array("id"), true)
      testGeneratedKeys(con, insertSql, Array("ID"), true)
      testGeneratedKeys(con, insertSql, Array("\"Id\""), "true".equals(qr))
      testGeneratedKeys(con, insertSql, Array("bad"), true)
    }

end TestReturningTests
