/*
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import org.postgresql.util.PSQLState

/**
 * Ported from pgjdbc's CloseOnCompletionTest.java (jdbc4/jdbc41).
 */
class CloseOnCompletionTests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  val connFixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ => {
      val c = TestUtil.openDB()
      TestUtil.createTable(c, "table1", "id integer")
      c
    },
    teardown = c => {
      TestUtil.dropTable(c, "table1")
      TestUtil.closeDB(c)
    }
  )

  connFixture.test("withoutCloseOnCompletion") { conn =>
    val stmt = conn.createStatement()
    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "*"))
    rs.close()
    assert(!stmt.isClosed())
  }

  connFixture.test("singleResultSet") { conn =>
    val stmt = conn.createStatement()
    stmt.closeOnCompletion()
    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "*"))
    rs.close()
    assert(stmt.isClosed())
  }

  connFixture.test("multipleResultSet") { conn =>
    val stmt = conn.createStatement()
    stmt.closeOnCompletion()
    stmt.execute(
      TestUtil.selectSQL("table1", "*") + ";" +
      TestUtil.selectSQL("table1", "*") + ";"
    )
    var rs = stmt.getResultSet()
    rs.close()
    assert(!stmt.isClosed())
    stmt.getMoreResults()
    rs = stmt.getResultSet()
    rs.close()
    assert(stmt.isClosed())
  }

  connFixture.test("noResultSet") { conn =>
    val stmt = conn.createStatement()
    stmt.closeOnCompletion()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "1"))
    assert(!stmt.isClosed())
  }

  connFixture.test("executeTwice") { conn =>
    val s = conn.prepareStatement("SELECT 1")
    s.executeQuery()
    s.executeQuery()
  }

  connFixture.test("closeOnCompletionExecuteTwice") { conn =>
    val s = conn.prepareStatement("SELECT 1")
    s.closeOnCompletion()
    s.executeQuery()
    try
      s.executeQuery()
    catch
      case ex: SQLException =>
        assertEquals(ex.getSQLState(), PSQLState.OBJECT_NOT_IN_STATE.getState())
  }
