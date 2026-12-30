/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import scala.concurrent.duration.*

class Jdbc3SavepointTests extends munit.FunSuite:

  override val munitTimeout = Duration(30, "s")

  val connectionFixture = FunFixture[Connection](
    setup = { _ =>
      val conn = TestUtil.openDB()
      TestUtil.createTable(conn, "savepointtable", "id int primary key")
      conn.setAutoCommit(false)
      conn
    },
    teardown = { conn =>
      conn.setAutoCommit(true)
      TestUtil.dropTable(conn, "savepointtable")
      TestUtil.closeDB(conn)
    }
  )

  private def addRow(conn: Connection, id: Int): Unit =
    val pstmt = conn.prepareStatement("INSERT INTO savepointtable VALUES (?)")
    pstmt.setInt(1, id)
    pstmt.executeUpdate()
    pstmt.close()

  private def countRows(conn: Connection): Int =
    val stmt = conn.createStatement()
    val rs = stmt.executeQuery("SELECT COUNT(*) FROM savepointtable")
    rs.next()
    val count = rs.getInt(1)
    rs.close()
    stmt.close()
    count

  connectionFixture.test("autoCommitFails") { conn =>
    conn.setAutoCommit(true)

    intercept[SQLException] {
      conn.setSavepoint()
    }

    intercept[SQLException] {
      conn.setSavepoint("spname")
    }
  }

  connectionFixture.test("cantMixSavepointTypes") { conn =>
    val namedSavepoint = conn.setSavepoint("named")
    val unNamedSavepoint = conn.setSavepoint()

    intercept[SQLException] {
      namedSavepoint.getSavepointId()
    }

    intercept[SQLException] {
      unNamedSavepoint.getSavepointName()
    }
  }

  connectionFixture.test("rollingBackToSavepoints") { conn =>
    val empty = conn.setSavepoint()
    addRow(conn, 1)
    val onerow = conn.setSavepoint("onerow")
    addRow(conn, 2)

    assertEquals(countRows(conn), 2)
    conn.rollback(onerow)
    assertEquals(countRows(conn), 1)
    conn.rollback(empty)
    assertEquals(countRows(conn), 0)
  }

  connectionFixture.test("globalRollbackWorks") { conn =>
    conn.setSavepoint()
    addRow(conn, 1)
    conn.setSavepoint("onerow")
    addRow(conn, 2)

    assertEquals(countRows(conn), 2)
    conn.rollback()
    assertEquals(countRows(conn), 0)
  }

  connectionFixture.test("continueAfterError") { conn =>
    addRow(conn, 1)
    val savepoint = conn.setSavepoint()
    try
      addRow(conn, 1)
      fail("Should have thrown duplicate key exception")
    catch
      case sqle: SQLException =>
        conn.rollback(savepoint)

    assertEquals(countRows(conn), 1)
    addRow(conn, 2)
    assertEquals(countRows(conn), 2)
  }

  connectionFixture.test("releaseSavepoint") { conn =>
    var savepoint = conn.setSavepoint("mysavepoint")
    conn.releaseSavepoint(savepoint)
    intercept[SQLException] {
      savepoint.getSavepointName()
    }

    savepoint = conn.setSavepoint()
    conn.releaseSavepoint(savepoint)
    intercept[SQLException] {
      savepoint.getSavepointId()
    }
  }

  connectionFixture.test("complicatedSavepointName") { conn =>
    val savepoint = conn.setSavepoint("name with spaces + \"quotes\"")
    conn.rollback(savepoint)
    conn.releaseSavepoint(savepoint)
  }

  connectionFixture.test("rollingBackToInvalidSavepointFails") { conn =>
    val sp1 = conn.setSavepoint()
    val sp2 = conn.setSavepoint()

    conn.rollback(sp1)
    intercept[SQLException] {
      conn.rollback(sp2)
    }
  }

  connectionFixture.test("rollbackMultipleTimes") { conn =>
    addRow(conn, 1)
    val savepoint = conn.setSavepoint()

    addRow(conn, 2)
    conn.rollback(savepoint)
    assertEquals(countRows(conn), 1)

    conn.rollback(savepoint)
    assertEquals(countRows(conn), 1)

    addRow(conn, 2)
    conn.rollback(savepoint)
    assertEquals(countRows(conn), 1)

    conn.releaseSavepoint(savepoint)
    assertEquals(countRows(conn), 1)
  }
