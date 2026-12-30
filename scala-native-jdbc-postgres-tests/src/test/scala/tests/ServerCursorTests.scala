/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, PreparedStatement, ResultSet}

/** Ported from pgjdbc's ServerCursorTest.java. */
class ServerCursorTests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  // This string contains a variety of different data:
  // three japanese characters representing "japanese" in japanese
  // the four characters "\000"
  // a null character
  // the seven ascii characters "english"
  private val DATA_STRING = "\u65E5\u672C\u8A9E\\000\u0000english"

  val cursorFixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      TestUtil.createTable(c, "test_fetch", "value integer, data bytea")
      c.setAutoCommit(false)
      c,
    teardown = c =>
      c.rollback()
      c.setAutoCommit(true)
      TestUtil.dropTable(c, "test_fetch")
      TestUtil.closeDB(c)
  )

  private def createRows(con: Connection, count: Int): Unit =
    val stmt = con.prepareStatement("insert into test_fetch(value, data) values(?, ?)")
    for i <- 0 until count do
      stmt.setInt(1, i + 1)
      stmt.setBytes(2, DATA_STRING.getBytes("UTF8"))
      stmt.executeUpdate()
    stmt.close()
    con.commit()

  // Test regular cursor fetching
  cursorFixture.test("basicFetch - regular cursor fetching") { con =>
    createRows(con, 1)

    var stmt = con.prepareStatement("declare test_cursor cursor for select * from test_fetch")
    stmt.execute()
    stmt.close()

    stmt = con.prepareStatement("fetch forward from test_cursor")
    val rs = stmt.executeQuery()
    while rs.next() do
      // there should only be one row returned
      assertEquals(rs.getInt(1), 1, "query value error")
      val dataBytes = rs.getBytes(2)
      assertEquals(new String(dataBytes, "UTF8"), DATA_STRING, "binary data got munged")
    rs.close()
    stmt.close()
  }

  // Test binary cursor fetching
  cursorFixture.test("binaryFetch - binary cursor fetching") { con =>
    createRows(con, 1)

    var stmt = con.prepareStatement("declare test_cursor binary cursor for select * from test_fetch")
    stmt.execute()
    stmt.close()

    stmt = con.prepareStatement("fetch forward from test_cursor")
    val rs = stmt.executeQuery()
    while rs.next() do
      // there should only be one row returned
      val dataBytes = rs.getBytes(2)
      assertEquals(new String(dataBytes, "UTF8"), DATA_STRING, "binary data got munged")
    rs.close()
    stmt.close()
  }
