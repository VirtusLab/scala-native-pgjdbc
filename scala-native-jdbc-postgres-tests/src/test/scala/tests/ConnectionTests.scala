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
import java.util.{HashMap, Properties}

import org.postgresql.PGConnection
import org.postgresql.PGProperty
import org.postgresql.core.{PGStream, QueryExecutor}
import org.postgresql.jdbc.PgConnection
import org.postgresql.util.PSQLState

/**
 * Ported from pgjdbc's ConnectionTest.java.
 *
 * Tests the internal functionality of org.postgresql.jdbc2.Connection and its superclass.
 */
class ConnectionTests extends BaseTest:

  // Fixture: creates the two test tables before each test, drops them after.
  // Some tests (readOnly_*, warnings, pGStreamSettings) open their own connections
  // with custom properties; they receive the fixture connection but may ignore it.
  val connFixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ => {
      val c = TestUtil.openDB()
      // Drop first in case a previous run left them behind
      TestUtil.dropTable(c, "test_a")
      TestUtil.dropTable(c, "test_c")
      TestUtil.createTable(c, "test_a", "imagename name,image oid,id int4")
      TestUtil.createTable(c, "test_c", "source text,cost money,imageid int4")
      c
    },
    teardown = c => {
      // Ensure we have an open connection for cleanup
      val cleanup = if c.isClosed() then TestUtil.openDB() else c
      // Reset autoCommit so DDL is not rolled back on close
      try cleanup.setAutoCommit(true) catch { case _: Exception => () }
      TestUtil.dropTable(cleanup, "test_a")
      TestUtil.dropTable(cleanup, "test_c")
      if cleanup ne c then cleanup.close()
      if !c.isClosed() then c.close()
    }
  )

  // --- createStatement ---
  connFixture.test("createStatement - tests the two forms of createStatement") { con =>
    // A standard Statement
    val stat = con.createStatement()
    assert(stat != null)
    stat.close()

    // Ask for Updateable ResultSets
    val stat2 = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    assert(stat2 != null)
    stat2.close()
  }

  // --- prepareStatement ---
  connFixture.test("prepareStatement - tests the two forms of prepareStatement") { con =>
    val sql = "select source,cost,imageid from test_c"

    // A standard PreparedStatement
    val stat = con.prepareStatement(sql)
    assert(stat != null)
    stat.close()

    // Ask for Updateable ResultSets
    val stat2 = con.prepareStatement(sql, ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    assert(stat2 != null)
    stat2.close()
  }

  // --- prepareCall ---
  connFixture.test("prepareCall - placeholder") { _ => () }

  // --- nativeSQL ---
  connFixture.test("nativeSQL - test SQL escape sequence processing") { con =>
    assertEquals(con.nativeSQL("{d '2005-01-24'}"), "DATE '2005-01-24'")
  }

  // --- transactions ---
  connFixture.test("transactions - test autoCommit, commit, and rollback") { con =>
    // Turn it off
    con.setAutoCommit(false)
    assert(!con.getAutoCommit())

    // Turn it back on
    con.setAutoCommit(true)
    assert(con.getAutoCommit())

    // Now test commit
    val st = con.createStatement()
    st.executeUpdate("insert into test_a (imagename,image,id) values ('comttest',1234,5678)")

    con.setAutoCommit(false)

    // Now update image to 9876 and commit
    st.executeUpdate("update test_a set image=9876 where id=5678")
    con.commit()
    var rs = st.executeQuery("select image from test_a where id=5678")
    assert(rs.next())
    assertEquals(rs.getInt(1), 9876)
    rs.close()

    // Now try to change it but rollback
    st.executeUpdate("update test_a set image=1111 where id=5678")
    con.rollback()
    rs = st.executeQuery("select image from test_a where id=5678")
    assert(rs.next())
    assertEquals(rs.getInt(1), 9876) // Should not change!
    rs.close()
  }

  // --- readOnly_always ---
  connFixture.test("readOnly_always - session and transaction read only with 'always' mode") { _ =>
    val props = new Properties()
    PGProperty.READ_ONLY_MODE.set(props, "always")
    val con = TestUtil.openDB(props)
    try {
      con.setAutoCommit(true)
      con.setReadOnly(true)
      assert(con.getAutoCommit())
      assert(con.isReadOnly())

      // Now test insert with auto commit true and read only
      val st = con.createStatement()
      try {
        st.executeUpdate("insert into test_a (imagename,image,id) values ('comttest',1234,5678)")
        fail("insert should have failed when read only")
      } catch {
        case e: SQLException =>
          assertStringContains(e.getMessage(), "read-only")
      }

      con.setAutoCommit(false)

      // auto commit false and read only
      try {
        st.executeUpdate("insert into test_a (imagename,image,id) values ('comttest',1234,5678)")
        fail("insert should have failed when read only")
      } catch {
        case e: SQLException =>
          assertStringContains(e.getMessage(), "read-only")
      }

      try {
        con.setReadOnly(false)
        fail("cannot set read only during transaction")
      } catch {
        case e: SQLException =>
          assertEquals(e.getSQLState(), PSQLState.ACTIVE_SQL_TRANSACTION.getState(),
            "Expecting <<cannot change transaction read-only>>")
      }

      // end the transaction
      con.rollback()

      // disable read only
      con.setReadOnly(false)

      assertEquals(st.executeUpdate("insert into test_a (imagename,image,id) values ('comttest',1234,5678)"), 1)

      // Now update image to 9876 and commit
      st.executeUpdate("update test_a set image=9876 where id=5678")
      con.commit()

      // back to read only for successful query
      con.setReadOnly(true)
      var rs = st.executeQuery("select image from test_a where id=5678")
      assert(rs.next())
      assertEquals(rs.getInt(1), 9876)
      rs.close()

      // Now try to change with auto commit false
      try {
        st.executeUpdate("update test_a set image=1111 where id=5678")
        fail("update should fail when read only")
      } catch {
        case e: SQLException =>
          assertStringContains(e.getMessage(), "read-only")
          con.rollback()
      }

      // test that value did not change
      rs = st.executeQuery("select image from test_a where id=5678")
      assert(rs.next())
      assertEquals(rs.getInt(1), 9876) // Should not change!
      rs.close()

      // repeat attempt to change with auto commit true
      con.setAutoCommit(true)

      try {
        st.executeUpdate("update test_a set image=1111 where id=5678")
        fail("update should fail when read only")
      } catch {
        case e: SQLException =>
          assertStringContains(e.getMessage(), "read-only")
      }

      // test that value did not change
      rs = st.executeQuery("select image from test_a where id=5678")
      assert(rs.next())
      assertEquals(rs.getInt(1), 9876) // Should not change!
      rs.close()
    } finally {
      TestUtil.closeDB(con)
    }
  }

  // --- readOnly_ignore ---
  connFixture.test("readOnly_ignore - session and transaction read only with 'ignore' mode") { _ =>
    val props = new Properties()
    PGProperty.READ_ONLY_MODE.set(props, "ignore")
    val con = TestUtil.openDB(props)
    try {
      con.setAutoCommit(true)
      con.setReadOnly(true)
      assert(con.getAutoCommit())
      assert(con.isReadOnly())

      // Now test insert with auto commit true and read only
      val st = con.createStatement()
      assertEquals(st.executeUpdate("insert into test_a (imagename,image,id) values ('comttest',1234,5678)"), 1)
      con.setAutoCommit(false)

      // Now update image to 9876 and commit
      st.executeUpdate("update test_a set image=9876 where id=5678")

      // back to read only for successful query
      var rs = st.executeQuery("select image from test_a where id=5678")
      assert(rs.next())
      assertEquals(rs.getInt(1), 9876)
      rs.close()

      con.rollback()

      // test that value did not change
      rs = st.executeQuery("select image from test_a where id=5678")
      assert(rs.next())
      assertEquals(rs.getInt(1), 1234) // Should not change!
      rs.close()
    } finally {
      TestUtil.closeDB(con)
    }
  }

  // --- readOnly_transaction ---
  connFixture.test("readOnly_transaction - session and transaction read only with 'transaction' mode") { _ =>
    val props = new Properties()
    PGProperty.READ_ONLY_MODE.set(props, "transaction")
    val con = TestUtil.openDB(props)
    try {
      con.setAutoCommit(false)
      con.setReadOnly(true)
      assert(!con.getAutoCommit())
      assert(con.isReadOnly())

      // Test insert with auto commit false and read only
      val st = con.createStatement()
      try {
        st.executeUpdate("insert into test_a (imagename,image,id) values ('comttest',1234,5678)")
        fail("insert should have failed when read only")
      } catch {
        case e: SQLException =>
          assertStringContains(e.getMessage(), "read-only")
      }

      con.rollback()

      con.setAutoCommit(true)
      assert(con.isReadOnly())
      // with autocommit true and read only, can still insert
      assertEquals(st.executeUpdate("insert into test_a (imagename,image,id) values ('comttest',1234,5678)"), 1)

      // Now update image to 9876
      st.executeUpdate("update test_a set image=9876 where id=5678")

      // successful query
      var rs = st.executeQuery("select image from test_a where id=5678")
      assert(rs.next())
      assertEquals(rs.getInt(1), 9876)
      rs.close()

      con.setAutoCommit(false)
      // Now try to change with auto commit false
      try {
        st.executeUpdate("update test_a set image=1111 where id=5678")
        fail("update should fail when read only")
      } catch {
        case e: SQLException =>
          assertStringContains(e.getMessage(), "read-only")
      }

      con.rollback()

      // test that value did not change
      rs = st.executeQuery("select image from test_a where id=5678")
      assert(rs.next())
      assertEquals(rs.getInt(1), 9876) // Should not change!
      rs.close()

      // repeat attempt to change with auto commit true
      con.setAutoCommit(true)

      assertEquals(st.executeUpdate("update test_a set image=1111 where id=5678"), 1)

      // test that value changed
      rs = st.executeQuery("select image from test_a where id=5678")
      assert(rs.next())
      assertEquals(rs.getInt(1), 1111)
      rs.close()
    } finally {
      TestUtil.closeDB(con)
    }
  }

  // --- isClosed ---
  connFixture.test("isClosed - simple test to see if isClosed works") { con =>
    // Should not say closed
    assert(!con.isClosed())

    TestUtil.closeDB(con)

    // Should now say closed
    assert(con.isClosed())
  }

  // --- warnings ---
  connFixture.test("warnings - test the warnings system") { _ =>
    val con = TestUtil.openDB()
    try {
      val testStr = "This Is OuR TeSt message"

      // The connection must be ours!
      assert(con.isInstanceOf[PGConnection])

      // Clear any existing warnings
      con.clearWarnings()

      // Set the test warning
      con.asInstanceOf[PgConnection].addWarning(new SQLWarning(testStr))

      // Retrieve it
      val warning = con.getWarnings()
      assert(warning != null)
      assertEquals(warning.getMessage(), testStr)

      // Finally test clearWarnings() this time there must be something to delete
      con.clearWarnings()
      assertEquals(con.getWarnings(), null)
    } finally {
      TestUtil.closeDB(con)
    }
  }

  // --- transactionIsolation ---
  connFixture.test("transactionIsolation - transaction isolation levels") { con =>
    val defaultLevel = con.getTransactionIsolation()

    // Begin a transaction
    con.setAutoCommit(false)

    // The isolation level should not have changed
    assertEquals(con.getTransactionIsolation(), defaultLevel)

    // Now run some tests with autocommit enabled
    con.setAutoCommit(true)

    assertEquals(con.getTransactionIsolation(), defaultLevel)

    con.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE)
    assertEquals(con.getTransactionIsolation(), Connection.TRANSACTION_SERIALIZABLE)

    con.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED)
    assertEquals(con.getTransactionIsolation(), Connection.TRANSACTION_READ_COMMITTED)

    // Test if a change of isolation level before beginning the
    // transaction affects the isolation level inside the transaction.
    con.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE)
    assertEquals(con.getTransactionIsolation(), Connection.TRANSACTION_SERIALIZABLE)
    con.setAutoCommit(false)
    assertEquals(con.getTransactionIsolation(), Connection.TRANSACTION_SERIALIZABLE)
    con.setAutoCommit(true)
    assertEquals(con.getTransactionIsolation(), Connection.TRANSACTION_SERIALIZABLE)
    con.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED)
    assertEquals(con.getTransactionIsolation(), Connection.TRANSACTION_READ_COMMITTED)
    con.setAutoCommit(false)
    assertEquals(con.getTransactionIsolation(), Connection.TRANSACTION_READ_COMMITTED)
    con.commit()

    // Test that getTransactionIsolation() does not actually start a new txn.
    // Shouldn't start a new transaction.
    con.getTransactionIsolation()
    // Should be ok -- we're not in a transaction.
    con.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE)
    // Should still be ok.
    con.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED)

    // Test that we can't change isolation mid-transaction
    val stmt = con.createStatement()
    stmt.executeQuery("SELECT 1") // Start transaction.
    stmt.close()

    try {
      con.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE)
      fail("Expected an exception when changing transaction isolation mid-transaction")
    } catch {
      case _: SQLException => // Ok.
    }

    con.rollback()
  }

  // --- typeMaps ---
  connFixture.test("typeMaps - JDBC2 Type mappings") { con =>
    // preserve the current map
    val oldmap = con.getTypeMap()

    // now change it for an empty one
    val newmap = new HashMap[String, Class[?]]()
    con.setTypeMap(newmap)
    assertEquals(con.getTypeMap(), newmap)

    // restore the old one
    con.setTypeMap(oldmap)
    assertEquals(con.getTypeMap(), oldmap)
  }

  // --- doubleClose ---
  connFixture.test("doubleClose - closing a Connection more than once is not an error") { _ =>
    val con = TestUtil.openDB()
    con.close()
    con.close()
  }

  // --- getTypeMapEmpty ---
  connFixture.test("getTypeMapEmpty - type map is empty and not null") { _ =>
    val con = TestUtil.openDB()
    try {
      val typeMap = con.getTypeMap()
      assert(typeMap != null)
      assert(typeMap.isEmpty(), "TypeMap should be empty")
    } finally {
      con.close()
    }
  }

  // --- pGStreamSettings ---
  // Scala Native on Linux: javalib returns getsockopt's SO_RCVBUF/SO_SNDBUF, which Linux doubles, where the JDK
  // halves it (scala-native/scala-native#5826), so the buffer sizes read back twice as large. Expected to fail
  // there until that is fixed; the test must pass everywhere else.
  private val pgStreamSettingsOptions: munit.TestOptions = {
    val options = munit.TestOptions("pGStreamSettings - PGStream socket settings are preserved")
    if (TestUtil.isScalaNative && System.getProperty("os.name") == "Linux") options.fail else options
  }

  connFixture.test(pgStreamSettingsOptions) { _ =>
    val con = TestUtil.openDB()
    try {
      val queryExecutor = con.asInstanceOf[PgConnection].getQueryExecutor()

      // pgjdbc reads the protected field through reflection; Scala Native has none, see PlatformTestAccess.
      val pgStream = PlatformTestAccess.pgStream(queryExecutor)
      pgStream.setNetworkTimeout(1000)
      pgStream.getSocket().setKeepAlive(true)
      pgStream.getSocket().setSendBufferSize(8192)
      pgStream.getSocket().setReceiveBufferSize(2048)
      val newStream = new PGStream(pgStream, 10)
      assertEquals(newStream.getSocket().getSoTimeout(), 1000)
      assertEquals(newStream.getSocket().getReceiveBufferSize(), 2048)
      assertEquals(newStream.getSocket().getSendBufferSize(), 8192)
      assert(newStream.getSocket().getKeepAlive())
    } finally {
      TestUtil.closeDB(con)
    }
  }

  // --- helpers ---

  private def assertStringContains(orig: String, toContain: String): Unit =
    if !orig.contains(toContain) then
      fail(s"expected [$orig] to contain [$toContain].")
end ConnectionTests
