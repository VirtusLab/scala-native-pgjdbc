/*
 * Copyright (c) 2022, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*

/** Ported from pgjdbc's ResultSetRefreshTest.java. */
class ResultSetRefreshTests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  val refreshConn: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      TestUtil.dropTable(c, "refresh_row_bad_ident")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "refresh_row_bad_ident")
      TestUtil.closeDB(c)
  )

  refreshConn.test("refreshRow - with data column that requires escaping") { con =>
    TestUtil.execute(con,
      "CREATE TABLE refresh_row_bad_ident (id int PRIMARY KEY, \"1 FROM refresh_row_bad_ident; SELECT 2; SELECT *\" int)")
    TestUtil.execute(con, "INSERT INTO refresh_row_bad_ident (id) VALUES (1), (2), (3)")

    val stmt = con.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_UPDATABLE)
    val rs = stmt.executeQuery("SELECT * FROM refresh_row_bad_ident")
    assert(rs.next())
    try
      rs.refreshRow()
    catch
      case ex: SQLException =>
        throw new RuntimeException(
          "ResultSet.refreshRow() did not handle escaping data column identifiers", ex)
    rs.close()
    stmt.close()
  }

  refreshConn.test("refreshRow - with key column that requires escaping") { con =>
    TestUtil.execute(con,
      "CREATE TABLE refresh_row_bad_ident (\"my key\" int PRIMARY KEY)")
    TestUtil.execute(con, "INSERT INTO refresh_row_bad_ident VALUES (1), (2), (3)")

    val stmt = con.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_UPDATABLE)
    val rs = stmt.executeQuery("SELECT * FROM refresh_row_bad_ident")
    assert(rs.next())
    try
      rs.refreshRow()
    catch
      case ex: SQLException =>
        throw new RuntimeException(
          "ResultSet.refreshRow() did not handle escaping key column identifiers", ex)
    rs.close()
    stmt.close()
  }
