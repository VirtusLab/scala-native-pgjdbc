/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, PreparedStatement, SQLException, Statement}
import java.util.Properties

import org.postgresql.core.BaseConnection

/**
 * Ported from pgjdbc's ColumnSanitiserEnabledTest.java.
 * Tests the behaviour of findColumnIndex when sanitiser is enabled (default).
 */
class ColumnSanitiserEnabledTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val conn = FunFixture[Connection](
    setup = _ =>
      val props = new Properties()
      props.setProperty("disableColumnSanitiser", "false")
      val c = TestUtil.openDB(props)
      assert(c.isInstanceOf[BaseConnection])
      val bc = c.asInstanceOf[BaseConnection]
      assert(!bc.isColumnSanitiserDisabled(),
        "Expected state [FALSE] of base connection configuration failed test.")
      TestUtil.createTable(c, "allmixedup",
        """id int primary key, "DESCRIPTION" varchar(40), "fOo" varchar(3)""")
      val data = c.createStatement()
      data.execute(TestUtil.insertSQL("allmixedup", "1,'mixed case test', 'bar'"))
      data.close()
      c,
    teardown = c =>
      TestUtil.dropTable(c, "allmixedup")
      TestUtil.closeDB(c)
  )

  private def findColumn(con: Connection, label: String, failOnNotFound: Boolean): Unit =
    val query = con.prepareStatement("select * from allmixedup")
    try
      val rs = query.executeQuery()
      // pgjdbc: TestUtil.findColumn(query, label), 0 when the query returns no rows or the column is not found
      val column =
        try if rs.next() then rs.findColumn(label) else 0
        catch case _: SQLException => 0
      if column == 0 && failOnNotFound then
        fail(s"Expected to find the column with the label [$label].")
    finally query.close()

  conn.test("tableColumnLowerNowFindFindLowerCaseColumn") { c =>
    findColumn(c, "id", true)
  }

  conn.test("tableColumnLowerNowFindFindUpperCaseColumn") { c =>
    findColumn(c, "ID", true)
  }

  conn.test("tableColumnLowerNowFindFindMixedCaseColumn") { c =>
    findColumn(c, "Id", true)
  }

  conn.test("tableColumnUpperNowFindFindLowerCaseColumn") { c =>
    findColumn(c, "description", true)
  }

  conn.test("tableColumnUpperNowFindFindUpperCaseColumn") { c =>
    findColumn(c, "DESCRIPTION", true)
  }

  conn.test("tableColumnUpperNowFindFindMixedCaseColumn") { c =>
    findColumn(c, "Description", true)
  }

  conn.test("tableColumnMixedNowFindLowerCaseColumn") { c =>
    findColumn(c, "foo", true)
  }

  conn.test("tableColumnMixedNowFindFindUpperCaseColumn") { c =>
    findColumn(c, "FOO", true)
  }

  conn.test("tableColumnMixedNowFindFindMixedCaseColumn") { c =>
    findColumn(c, "fOo", true)
  }

end ColumnSanitiserEnabledTests
