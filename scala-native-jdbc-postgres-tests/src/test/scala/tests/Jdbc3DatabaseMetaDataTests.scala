/*
 * Copyright (c) 2008, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.Connection
import java.sql.Types

/** Ported from pgjdbc's test/jdbc3/DatabaseMetaDataTest.java. */
class Jdbc3DatabaseMetaDataTests extends munit.FunSuite {

  private var conn: Connection = null

  override def beforeEach(context: BeforeEach): Unit = {
    conn = TestUtil.openDB()
    val stmt = conn.createStatement()
    stmt.execute("CREATE DOMAIN mydom AS int")
    stmt.execute("CREATE TABLE domtab (a mydom)")
  }

  override def afterEach(context: AfterEach): Unit = {
    val stmt = conn.createStatement()
    stmt.execute("DROP TABLE domtab")
    stmt.execute("DROP DOMAIN mydom")
    TestUtil.closeDB(conn)
  }

  test("getColumnsForDomain_whenCatalogArgPercentSign_expectNoResults") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getColumns("%", "%", "domtab", "%")
    assert(!rs.next())
  }

  test("getColumnsForDomain") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getColumns(null, "%", "domtab", "%")
    assert(rs.next())
    assertEquals(rs.getString("COLUMN_NAME"), "a")
    assertEquals(rs.getInt("DATA_TYPE"), Types.DISTINCT)
    assertEquals(rs.getString("TYPE_NAME"), "mydom")
    assertEquals(rs.getInt("SOURCE_DATA_TYPE"), Types.INTEGER)
    assert(!rs.next())
  }

}
