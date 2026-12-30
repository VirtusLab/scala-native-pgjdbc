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

import org.postgresql.PGConnection
import org.postgresql.ds.common.BaseDataSource
import org.postgresql.util.PSQLException

import javax.naming.NamingException

/**
 * Ported from pgjdbc's BaseDataSourceTest.java.
 * Common tests for all the BaseDataSource implementations.
 * Abstract class - subclasses must implement initializeDataSource().
 */
abstract class BaseDataSourceTests extends munit.FunSuite:
  val DATA_SOURCE_JNDI = "BaseDataSource"

  protected var bds: BaseDataSource = null
  protected var con: Connection = null

  protected def initializeDataSource(): Unit

  protected def getDataSourceConnection(): Connection =
    if bds == null then initializeDataSource()
    bds.getConnection()

  protected def setupDataSource(bds: BaseDataSource): Unit =
    bds.setServerName(TestUtil.getServer())
    bds.setPortNumber(TestUtil.getPort().toInt)
    bds.setDatabaseName(TestUtil.getDatabase())
    bds.setUser(TestUtil.getUser())
    bds.setPassword(TestUtil.getPassword())
    bds.setPrepareThreshold(TestUtil.getPrepareThreshold())
    bds.setProtocolVersion(TestUtil.getProtocolVersion())

  lazy val dsFixture: FunFixture[Unit] = FunFixture[Unit](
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
      if con != null then
        try con.close() catch case _: Exception => ()
      val c = TestUtil.openDB()
      TestUtil.dropTable(c, "poolingtest")
      TestUtil.closeDB(c)
  )

  dsFixture.test("testCreateDataSource") { _ =>
    initializeDataSource()
  }

  dsFixture.test("testGetConnection") { _ =>
    con = getDataSourceConnection()
    con.close()
  }

  dsFixture.test("testUseConnection") { _ =>
    con = getDataSourceConnection()
    val st = con.createStatement()
    val rs = st.executeQuery("SELECT COUNT(*) FROM poolingtest")
    assert(rs.next(), "Should have one row in SELECT COUNT result set")
    val count = rs.getInt(1)
    assert(!rs.next(), "Should only have one row in SELECT COUNT result set")
    assertEquals(count, 2, s"Count returned $count expecting 2")
    rs.close()
    st.close()
    con.close()
  }

  dsFixture.test("testDdlOverConnection") { _ =>
    con = getDataSourceConnection()
    TestUtil.createTable(con, "poolingtest", "id int4 not null primary key, name varchar(50)")
    con.close()
  }

  protected def testNotPooledEnabled: Boolean = true

  if testNotPooledEnabled then
    dsFixture.test("testNotPooledConnection") { _ =>
      val con1 = getDataSourceConnection()
      con1.close()
      val con2 = getDataSourceConnection()
      con2.close()
      assert(con1 ne con2)
    }

  dsFixture.test("testPGConnection") { _ =>
    con = getDataSourceConnection()
    try
      con.asInstanceOf[PGConnection].getNotifications()
      con.close()
    catch
      case e: Exception =>
        fail(s"Unable to call PGConnection method on pooled connection due to ${e.getClass.getName} (${e.getMessage})")
  }

  dsFixture.test("testJndi") { _ =>
    // Scala Native: there is no javax.naming.InitialContext; PlatformTestAccess.jndiRebindAndLookup
    // reproduces pgjdbc's MiniJndiContext round trip (Reference + PGObjectFactory) without it.
    initializeDataSource()
    val oldbds = bds
    val oldurl = bds.getURL()
    try
      // pgjdbc: InitialContext ic = getInitialContext(); ic.rebind(DATA_SOURCE_JNDI, bds);
      // bds = (BaseDataSource) ic.lookup(DATA_SOURCE_JNDI). The JVM helper does exactly that with
      // pgjdbc's MiniJndiContext.
      bds = PlatformTestAccess.jndiRebindAndLookup(DATA_SOURCE_JNDI, bds).asInstanceOf[BaseDataSource]
      assertNotEquals(bds, null, "Got null looking up DataSource from JNDI!")
      compareJndiDataSource(oldbds, bds)
    catch
      case e: NamingException =>
        fail(e.getMessage)

    val oldbds2 = bds
    val url = bds.getURL()
    // inline testUseConnection
    con = getDataSourceConnection()
    val st = con.createStatement()
    val rs = st.executeQuery("SELECT COUNT(*) FROM poolingtest")
    assert(rs.next(), "Should have one row in SELECT COUNT result set")
    val jndiCount = rs.getInt(1)
    assert(!rs.next(), "Should only have one row in SELECT COUNT result set")
    assertEquals(jndiCount, 2, s"Count returned $jndiCount expecting 2")
    rs.close()
    st.close()
    con.close()

    assert(oldbds2 eq bds, s"Test should not have changed DataSource ($bds != $oldbds2)!")
    assertEquals(oldurl, url, "Test should not have changed DataSource URL")
  }

  protected def compareJndiDataSource(oldbds: BaseDataSource, newbds: BaseDataSource): Unit =
    assert(!(oldbds eq newbds), "DataSource was dereferenced, should have been serialized or recreated")

end BaseDataSourceTests
