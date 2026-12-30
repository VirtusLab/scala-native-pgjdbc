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

import org.postgresql.ds.common.BaseDataSource
import org.postgresql.jdbc2.optional.PoolingDataSource

/**
 * Ported from pgjdbc's PoolingDataSourceTest.java.
 * Minimal tests for pooling DataSource.
 */
class PoolingDataSourceTests extends BaseDataSourceTests:
  private val DS_NAME = "JDBC 2 SE Test DataSource"

  override protected def initializeDataSource(): Unit =
    if bds == null then
      bds = new PoolingDataSource()
      setupDataSource(bds)
      bds.asInstanceOf[PoolingDataSource].setDataSourceName(DS_NAME)
      bds.asInstanceOf[PoolingDataSource].setInitialConnections(2)
      bds.asInstanceOf[PoolingDataSource].setMaxConnections(10)

  override lazy val dsFixture: FunFixture[Unit] = FunFixture[Unit](
    setup = _ =>
      bds = null
      con = null
      val c = TestUtil.openDB()
      TestUtil.createTable(c, "poolingtest", "id int4 not null primary key, name varchar(50)")
      val stmt = c.createStatement()
      stmt.executeUpdate("INSERT INTO poolingtest VALUES (1, 'Test Row 1')")
      stmt.executeUpdate("INSERT INTO poolingtest VALUES (2, 'Test Row 2')")
      stmt.close()
      TestUtil.closeDB(c),
    teardown = _ =>
      if bds.isInstanceOf[PoolingDataSource] then
        try bds.asInstanceOf[PoolingDataSource].close() catch case _: Exception => ()
      if con != null then
        try con.close() catch case _: Exception => ()
      val c = TestUtil.openDB()
      TestUtil.dropTable(c, "poolingtest")
      TestUtil.closeDB(c)
  )

  // Override: pooling DS *should* pool, so skip the base class non-pooled assertion
  protected override def testNotPooledEnabled: Boolean = false

  dsFixture.test("testPooledConnection") { _ =>
    con = getDataSourceConnection()
    val name = con.toString
    con.close()
    con = getDataSourceConnection()
    val name2 = con.toString
    con.close()
    assertEquals(name, name2, "Pooled DS doesn't appear to be pooling connections!")
  }

  // Override JNDI comparison: for pooling DS, the desired behavior is dereferencing
  override protected def compareJndiDataSource(oldbds: BaseDataSource, newbds: BaseDataSource): Unit =
    assert(oldbds eq newbds, "DataSource was serialized or recreated, should have been dereferenced")

  dsFixture.test("testCantReuseName") { _ =>
    initializeDataSource()
    val pds = new PoolingDataSource()
    intercept[IllegalArgumentException] {
      pds.setDataSourceName(DS_NAME)
    }
  }

  dsFixture.test("testDoubleConnectionClose") { _ =>
    con = getDataSourceConnection()
    con.close()
    con.close()
  }

  dsFixture.test("testDoubleStatementClose") { _ =>
    con = getDataSourceConnection()
    val stmt = con.createStatement()
    stmt.close()
    stmt.close()
    con.close()
  }

  dsFixture.test("testConnectionObjectMethods") { _ =>
    con = getDataSourceConnection()
    val conRef = con
    assertEquals(con, conRef)
    val hc1 = con.hashCode()
    con.close()
    val hc2 = con.hashCode()
    assertEquals(con, conRef)
    assertEquals(hc1, hc2)
  }

  dsFixture.test("testStatementObjectMethods") { _ =>
    con = getDataSourceConnection()
    val stmt = con.createStatement()
    val rs = stmt.executeQuery("SELECT 1")
    val stmtRef = stmt
    assertEquals(stmt, stmtRef)
    val hc1 = stmt.hashCode()
    stmt.close()
    val hc2 = stmt.hashCode()
    assertEquals(stmt, stmtRef)
    assertEquals(hc1, hc2)
  }

end PoolingDataSourceTests
