/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.*
import java.sql.*
import java.util.ArrayList

import org.postgresql.core.ServerVersion
import org.postgresql.ds.PGConnectionPoolDataSource
import org.postgresql.jdbc2.optional.ConnectionPool

import javax.sql.{ConnectionEvent, ConnectionEventListener, PooledConnection}

/**
 * Ported from pgjdbc's ConnectionPoolTest.java.
 * Tests for the ConnectionPoolDataSource and PooledConnection implementations.
 */
class ConnectionPoolTests extends BaseDataSourceTests:

  private val connections = new ArrayList[PooledConnection]()

  override protected def initializeDataSource(): Unit =
    if bds == null then
      bds = new ConnectionPool()
      setupDataSource(bds)

  override lazy val dsFixture: FunFixture[Unit] = FunFixture[Unit](
    setup = _ =>
      bds = null
      con = null
      connections.clear()
      val c = TestUtil.openDB()
      TestUtil.createTable(c, "poolingtest", "id int4 not null primary key, name varchar(50)")
      val stmt = c.createStatement()
      stmt.executeUpdate("INSERT INTO poolingtest VALUES (1, 'Test Row 1')")
      stmt.executeUpdate("INSERT INTO poolingtest VALUES (2, 'Test Row 2')")
      stmt.close()
      TestUtil.closeDB(c),
    teardown = _ =>
      val it = connections.iterator()
      while it.hasNext() do
        try it.next().close() catch case _: Exception => ()
      if con != null then
        try con.close() catch case _: Exception => ()
      val c = TestUtil.openDB()
      TestUtil.dropTable(c, "poolingtest")
      TestUtil.closeDB(c)
  )

  override protected def getDataSourceConnection(): Connection =
    initializeDataSource()
    val pc = getPooledConnection()
    pc.addConnectionEventListener(new ConnectionEventListener:
      override def connectionClosed(event: ConnectionEvent): Unit =
        try pc.close()
        catch case e: SQLException => fail(s"Unable to close PooledConnection: $e")
      override def connectionErrorOccurred(event: ConnectionEvent): Unit = ()
    )
    pc.getConnection()

  protected def getPooledConnection(): PooledConnection =
    initializeDataSource()
    val c = bds.asInstanceOf[PGConnectionPoolDataSource].getPooledConnection()
    connections.add(c)
    c

  dsFixture.test("testPoolReuse") { _ =>
    val pc = getPooledConnection()
    con = pc.getConnection()
    val name = con.toString
    con.close()
    con = pc.getConnection()
    val name2 = con.toString
    con.close()
    pc.close()
    assertEquals(name, name2, "Physical connection doesn't appear to be reused across PooledConnection wrappers")
  }

  dsFixture.test("testPoolCloseOldWrapper") { _ =>
    val pc = getPooledConnection()
    con = pc.getConnection()
    val con2 = pc.getConnection()
    intercept[SQLException] {
      con.createStatement()
    }
    con2.close()
    pc.close()
  }

  dsFixture.test("testPoolNewWrapper") { _ =>
    val pc = getPooledConnection()
    con = pc.getConnection()
    val con2 = pc.getConnection()
    con2.close()
    pc.close()
    assert(con ne con2, "Two calls to PooledConnection.getConnection should not return the same connection wrapper")
  }

  dsFixture.test("testCloseEvent") { _ =>
    val pc = getPooledConnection()
    val cc = new CountClose()
    pc.addConnectionEventListener(cc)
    con = pc.getConnection()
    assertEquals(cc.getCount(), 0)
    assertEquals(cc.getErrorCount(), 0)
    con.close()
    assertEquals(cc.getCount(), 1)
    assertEquals(cc.getErrorCount(), 0)
    con = pc.getConnection()
    assertEquals(cc.getCount(), 1)
    assertEquals(cc.getErrorCount(), 0)
    con.close()
    assertEquals(cc.getCount(), 2)
    assertEquals(cc.getErrorCount(), 0)
    // a double close shouldn't fire additional events
    con.close()
    assertEquals(cc.getCount(), 2)
    assertEquals(cc.getErrorCount(), 0)
    pc.close()
  }

  dsFixture.test("testNoCloseEvent") { _ =>
    val pc = getPooledConnection()
    val cc = new CountClose()
    pc.addConnectionEventListener(cc)
    con = pc.getConnection()
    assertEquals(cc.getCount(), 0)
    assertEquals(cc.getErrorCount(), 0)
    con.close()
    assertEquals(cc.getCount(), 1)
    assertEquals(cc.getErrorCount(), 0)
    pc.removeConnectionEventListener(cc)
    con = pc.getConnection()
    assertEquals(cc.getCount(), 1)
    assertEquals(cc.getErrorCount(), 0)
    con.close()
    assertEquals(cc.getCount(), 1)
    assertEquals(cc.getErrorCount(), 0)
  }

  dsFixture.test("testInlineCloseEvent") { _ =>
    val pc = getPooledConnection()
    val rc1 = new RemoveClose()
    val rc2 = new RemoveClose()
    val rc3 = new RemoveClose()
    pc.addConnectionEventListener(rc1)
    pc.addConnectionEventListener(rc2)
    pc.addConnectionEventListener(rc3)
    con = pc.getConnection()
    con.close()
    con = pc.getConnection()
    con.close()
  }

  dsFixture.test("testAutomaticCloseEvent") { _ =>
    val pc = getPooledConnection()
    val cc = new CountClose()
    pc.addConnectionEventListener(cc)
    con = pc.getConnection()
    assertEquals(cc.getCount(), 0)
    assertEquals(cc.getErrorCount(), 0)
    con.close()
    assertEquals(cc.getCount(), 1)
    assertEquals(cc.getErrorCount(), 0)
    con = pc.getConnection()
    assertEquals(cc.getCount(), 1)
    assertEquals(cc.getErrorCount(), 0)
    // Open a 2nd connection, causing the first to be closed. No event should be generated.
    val con2 = pc.getConnection()
    assert(con.isClosed(), "Connection handle was not closed when new handle was opened")
    assertEquals(cc.getCount(), 1)
    assertEquals(cc.getErrorCount(), 0)
    con2.close()
    assertEquals(cc.getCount(), 2)
    assertEquals(cc.getErrorCount(), 0)
    pc.close()
  }

  dsFixture.test("testIsClosed") { _ =>
    val pc = getPooledConnection()
    con = pc.getConnection()
    assert(!con.isClosed())
    con.close()
    assert(con.isClosed())
    con = pc.getConnection()
    val con2 = pc.getConnection()
    assert(con.isClosed())
    assert(!con2.isClosed())
    con2.close()
    assert(con.isClosed())
    pc.close()
  }

  dsFixture.test("testBackendIsClosed") { _ =>
    val pc = getPooledConnection()
    con = pc.getConnection()
    assert(!con.isClosed())

    // Scala Native: unwrapped. pgjdbc passes the pooled proxy, for which haveMinimumServerVersion always returns
    // false, so its test is always skipped.
    val pgCon = con.unwrap(classOf[org.postgresql.PGConnection]).asInstanceOf[Connection]
    assume(TestUtil.haveMinimumServerVersion(pgCon, ServerVersion.v8_4), "pg_terminate_backend requires PostgreSQL 8.4+")

    TestUtil.terminateBackend(con)
    intercept[SQLException] {
      TestUtil.executeQuery(con, "SELECT 1")
    }
    assert(con.isClosed())
  }

  dsFixture.test("testStatementConnection") { _ =>
    val pc = getPooledConnection()
    con = pc.getConnection()
    val s = con.createStatement()
    val conRetrieved = s.getConnection()
    assertEquals(con.getClass, conRetrieved.getClass)
    assertEquals(con, conRetrieved)
  }

  dsFixture.test("testStatementProxy") { _ =>
    val pc = getPooledConnection()
    con = pc.getConnection()
    val s = con.createStatement()
    intercept[SQLException] {
      s.executeQuery("SELECT * FROM THIS_TABLE_SHOULD_NOT_EXIST")
    }
  }

  dsFixture.test("testPreparedStatementConnection") { _ =>
    val pc = getPooledConnection()
    con = pc.getConnection()
    val s = con.prepareStatement("select 'x'")
    val conRetrieved = s.getConnection()
    assertEquals(con.getClass, conRetrieved.getClass)
    assertEquals(con, conRetrieved)
  }

  dsFixture.test("testCallableStatementConnection") { _ =>
    val pc = getPooledConnection()
    con = pc.getConnection()
    val s = con.prepareCall("select 'x'")
    val conRetrieved = s.getConnection()
    assertEquals(con.getClass, conRetrieved.getClass)
    assertEquals(con, conRetrieved)
  }

  dsFixture.test("testStatementsProxyPGStatement") { _ =>
    val pc = getPooledConnection()
    con = pc.getConnection()

    val s = con.createStatement()
    s.asInstanceOf[org.postgresql.PGStatement].isUseServerPrepare()

    val ps = con.prepareStatement("select 'x'")
    ps.asInstanceOf[org.postgresql.PGStatement].isUseServerPrepare()

    val cs = con.prepareCall("select 'x'")
    cs.asInstanceOf[org.postgresql.PGStatement].isUseServerPrepare()
  }

  dsFixture.test("testSerializable") { _ =>
    val pool = new ConnectionPool()
    pool.setDefaultAutoCommit(false)
    pool.setServerName("db.myhost.com")
    pool.setDatabaseName("mydb")
    pool.setUser("user")
    pool.setPassword("pass")
    pool.setPortNumber(1111)

    // Scala Native: no Java object serialization, see TestUtil.NoJavaSerialization.
    assume(!TestUtil.isScalaNative, TestUtil.NoJavaSerialization)
    val baos = new ByteArrayOutputStream()
    val oos = new ObjectOutputStream(baos)
    oos.writeObject(pool)

    val bais = new ByteArrayInputStream(baos.toByteArray())
    val ois = new ObjectInputStream(bais)
    val pool2 = ois.readObject().asInstanceOf[ConnectionPool]

    assertEquals(pool.isDefaultAutoCommit(), pool2.isDefaultAutoCommit())
    assertEquals(pool.getServerName(), pool2.getServerName())
    assertEquals(pool.getDatabaseName(), pool2.getDatabaseName())
    assertEquals(pool.getUser(), pool2.getUser())
    assertEquals(pool.getPassword(), pool2.getPassword())
    assertEquals(pool.getPortNumber(), pool2.getPortNumber())
  }

  // Helper classes

  private class RemoveClose extends ConnectionEventListener:
    override def connectionClosed(event: ConnectionEvent): Unit =
      event.getSource.asInstanceOf[PooledConnection].removeConnectionEventListener(this)
    override def connectionErrorOccurred(event: ConnectionEvent): Unit =
      event.getSource.asInstanceOf[PooledConnection].removeConnectionEventListener(this)

  private class CountClose extends ConnectionEventListener:
    private var count = 0
    private var errorCount = 0
    override def connectionClosed(event: ConnectionEvent): Unit = count += 1
    override def connectionErrorOccurred(event: ConnectionEvent): Unit = errorCount += 1
    def getCount(): Int = count
    def getErrorCount(): Int = errorCount

end ConnectionPoolTests
