/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, Timestamp}
import java.util.Arrays
import java.util.Random

import javax.sql.{XAConnection, XADataSource}
import javax.transaction.xa.{XAException, XAResource, Xid}

import org.postgresql.ds.common.BaseDataSource
import org.postgresql.xa.PGXADataSource

/**
 * Ported from pgjdbc's xa/XADataSourceTest.java.
 */
class XADataSourceTests extends munit.FunSuite:
  import XADataSourceTests.*

  private val xaDs: XADataSource = new PGXADataSource()
  setupDataSource(xaDs.asInstanceOf[PGXADataSource])

  private var dbConn: Connection = null
  private var connIsSuper: Boolean = false

  private var xaconn: XAConnection = null
  private var xaRes: XAResource = null
  private var conn: Connection = null

  // pgjdbc calls the static BaseDataSourceTest.setupDataSource; our BaseDataSourceTests is an abstract
  // munit suite whose setupDataSource is a protected instance method, so this is a verbatim copy of it
  // (same as CaseOptimiserDataSourceTests does).
  private def setupDataSource(bds: BaseDataSource): Unit =
    bds.setServerName(TestUtil.getServer())
    // our TestUtil.getPort() returns the String form; pgjdbc's returns int
    bds.setPortNumber(TestUtil.getPort().toInt)
    bds.setDatabaseName(TestUtil.getDatabase())
    bds.setUser(TestUtil.getUser())
    bds.setPassword(TestUtil.getPassword())
    bds.setPrepareThreshold(TestUtil.getPrepareThreshold())
    bds.setProtocolVersion(TestUtil.getProtocolVersion())

  override def beforeAll(): Unit =
    val con = TestUtil.openDB()
    try assume(isPreparedTransactionEnabled(con), "max_prepared_transactions should be non-zero for XA tests")
    finally con.close()

  private def setUp(): Unit =
    dbConn = TestUtil.openDB()

    // Check if we're operating as a superuser; some tests require it.
    val st = dbConn.createStatement()
    st.executeQuery("SHOW is_superuser;")
    val rs = st.getResultSet()
    rs.next() // One row is guaranteed
    connIsSuper = rs.getBoolean(1) // One col is guaranteed
    st.close()

    TestUtil.createTable(dbConn, "testxa1", "foo int")
    TestUtil.createTable(dbConn, "testxa2", "foo int primary key")
    TestUtil.createTable(dbConn, "testxa3", "foo int references testxa2(foo) deferrable")

    clearAllPrepared()

    xaconn = xaDs.getXAConnection()
    xaRes = xaconn.getXAResource()
    conn = xaconn.getConnection()

  private def tearDown(): Unit =
    try xaconn.close()
    catch case _: Exception => ()

    clearAllPrepared()
    TestUtil.dropTable(dbConn, "testxa3")
    TestUtil.dropTable(dbConn, "testxa2")
    TestUtil.dropTable(dbConn, "testxa1")
    TestUtil.closeDB(dbConn)

  private val xaFixture: FunFixture[Unit] = FunFixture[Unit](
    setup = _ => setUp(),
    teardown = _ => tearDown()
  )

  private def clearAllPrepared(): Unit =
    val con = xaDs.getXAConnection()
    val xaResource = con.getXAResource()
    try
      // Get the first batch of the xids
      var xids = xaResource.recover(XAResource.TMSTARTRSCAN)
      while xids.length != 0 do
        for xid <- xids do xaResource.rollback(xid)
        // Get the next batch of the xids
        xids = xaResource.recover(XAResource.TMNOFLAGS)
    finally
      xaResource.recover(XAResource.TMENDRSCAN)
      con.close()

  /*
   * Check that the equals method works for the connection wrapper returned by
   * PGXAConnection.getConnection().
   */
  xaFixture.test("wrapperEquals") { _ =>
    assertEquals(conn, conn, "Wrappers should be equal")
    // [Any, Any] keeps JUnit's (unexpected, actual) operand order, so the comparison is `null == conn` and
    // `"dummy string object".equals(conn)` exactly as in JUnit; munit would otherwise reject unrelated types.
    assertNotEquals[Any, Any](null, conn, "Wrapper should be unequal to null")
    assertNotEquals[Any, Any]("dummy string object", conn, "Wrapper should be unequal to unrelated object")
  }

  xaFixture.test("onePhase") { _ =>
    val xid = new CustomXid(1)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    conn.createStatement().executeQuery("SELECT * FROM testxa1")
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.commit(xid, true)
  }

  xaFixture.test("twoPhaseCommit") { _ =>
    val xid = new CustomXid(1)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    conn.createStatement().executeQuery("SELECT * FROM testxa1")
    xaRes.end(xid, XAResource.TMSUCCESS)
    assertEquals(xaRes.prepare(xid), XAResource.XA_OK)
    xaRes.commit(xid, false)
  }

  xaFixture.test("twoPhasePrepareReadOnly") { _ =>
    val xid = new CustomXid(1)
    conn.setReadOnly(true)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    conn.createStatement().executeQuery("SELECT * FROM testxa1")
    xaRes.end(xid, XAResource.TMSUCCESS)
    assertEquals(xaRes.prepare(xid), XAException.XA_RDONLY)
    xaRes.commit(xid, false)
  }

  xaFixture.test("closeBeforeCommit") { _ =>
    val xid = new CustomXid(5)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    assertEquals(conn.createStatement().executeUpdate("INSERT INTO testxa1 VALUES (1)"), 1)
    conn.close()
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.commit(xid, true)

    val rs = dbConn.createStatement().executeQuery("SELECT foo FROM testxa1")
    assert(rs.next())
    assertEquals(rs.getInt(1), 1)
  }

  xaFixture.test("recover") { _ =>
    val xid = new CustomXid(12345)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    conn.createStatement().executeQuery("SELECT * FROM testxa1")
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)

    {
      val recoveredXidArray = xaRes.recover(XAResource.TMSTARTRSCAN)

      // `exists` replaces the Java for-loop with its early `break`
      val recoveredXid = recoveredXidArray.exists(aRecoveredXidArray => xid.equals(aRecoveredXidArray))

      assert(recoveredXid, "Did not recover prepared xid")
      assertEquals(xaRes.recover(XAResource.TMNOFLAGS).length, 0)
    }

    xaRes.rollback(xid)

    {
      val recoveredXidArray = xaRes.recover(XAResource.TMSTARTRSCAN)

      // pgjdbc compares xaRes (not xid) here; kept verbatim to stay 1:1 with the upstream test.
      val recoveredXid = recoveredXidArray.exists(aRecoveredXidArray => xaRes.equals(aRecoveredXidArray))

      assert(!recoveredXid, "Recovered rolled back xid")
    }
  }

  xaFixture.test("rollback") { _ =>
    val xid = new CustomXid(3)

    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)
    xaRes.rollback(xid)
  }

  xaFixture.test("rollbackWithoutPrepare") { _ =>
    val xid = new CustomXid(4)

    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.rollback(xid)
  }

  xaFixture.test("autoCommit") { _ =>
    val xid = new CustomXid(6)

    // When not in an XA transaction, autocommit should be true
    // per normal JDBC rules.
    assert(conn.getAutoCommit())

    // When in an XA transaction, autocommit should be false
    xaRes.start(xid, XAResource.TMNOFLAGS)
    assert(!conn.getAutoCommit())
    xaRes.end(xid, XAResource.TMSUCCESS)
    assert(!conn.getAutoCommit())
    xaRes.commit(xid, true)
    assert(conn.getAutoCommit())

    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)
    assert(conn.getAutoCommit())
    xaRes.commit(xid, false)
    assert(conn.getAutoCommit())

    // Check that autocommit is reset to true after a 1-phase rollback
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.rollback(xid)
    assert(conn.getAutoCommit())

    // Check that autocommit is reset to true after a 2-phase rollback
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)
    xaRes.rollback(xid)
    assert(conn.getAutoCommit())

    // Check that autoCommit is set correctly after a getConnection-call
    conn = xaconn.getConnection()
    assert(conn.getAutoCommit())

    xaRes.start(xid, XAResource.TMNOFLAGS)

    conn.createStatement().executeQuery("SELECT * FROM testxa1")

    val ts1 = getTransactionTimestamp(conn)

    conn.close()
    conn = xaconn.getConnection()
    assert(!conn.getAutoCommit())

    val ts2 = getTransactionTimestamp(conn)

    /*
     * Check that we're still in the same transaction. close+getConnection() should not rollback the
     * XA-transaction implicitly.
     */
    assertEquals(ts2, ts1)

    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)
    xaRes.rollback(xid)
    assert(conn.getAutoCommit())
  }

  xaFixture.test("endThenJoin") { _ =>
    val xid = new CustomXid(5)

    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.start(xid, XAResource.TMJOIN)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.commit(xid, true)
  }

  xaFixture.test("restoreOfAutoCommit") { _ =>
    conn.setAutoCommit(false)

    var xid: Xid = new CustomXid(14)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.commit(xid, true)

    assert(
      !conn.getAutoCommit(),
      "XaResource should have restored connection autocommit mode after commit or rollback to the initial state."
    )

    // Test true case
    conn.setAutoCommit(true)

    xid = new CustomXid(15)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.commit(xid, true)

    assert(
      conn.getAutoCommit(),
      "XaResource should have restored connection autocommit mode after commit or rollback to the initial state."
    )
  }

  xaFixture.test("restoreOfAutoCommitEndThenJoin") { _ =>
    // Test with TMJOIN
    conn.setAutoCommit(true)

    val xid = new CustomXid(16)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.start(xid, XAResource.TMJOIN)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.commit(xid, true)

    assert(
      conn.getAutoCommit(),
      "XaResource should have restored connection autocommit mode after start(TMNOFLAGS) end() start(TMJOIN) and then commit or rollback to the initial state."
    )
  }

  /**
   * Test how the driver responds to rolling back a transaction that has already been rolled back.
   * Check the driver reports the xid does not exist. The db knows the fact. ERROR: prepared
   * transaction with identifier "blah" does not exist
   */
  xaFixture.test("repeatedRolledBack") { _ =>
    val xid = new CustomXid(654321)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)
    // tm crash
    xaRes.recover(XAResource.TMSTARTRSCAN)
    xaRes.rollback(xid)
    try
      xaRes.rollback(xid)
      fail("Rollback was successful")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_NOTA, "Checking the errorCode is XAER_NOTA indicating the " + "xid does not exist.")
  }

  /**
   * Invoking prepare on already prepared {@link Xid} causes {@link XAException} being thrown
   * with error code {@link XAException#XAER_PROTO}.
   */
  xaFixture.test("preparingPreparedXid") { _ =>
    val xid = new CustomXid(1)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)
    try
      xaRes.prepare(xid)
      fail("Prepare is expected to fail with XAER_PROTO as xid was already prepared")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_PROTO, "Prepare call on already prepared xid " + xid + " expects XAER_PROTO")
    finally xaRes.rollback(xid)
  }

  /**
   * Invoking commit on already committed {@link Xid} causes {@link XAException} being thrown
   * with error code {@link XAException#XAER_NOTA}.
   */
  xaFixture.test("committingCommittedXid") { _ =>
    val xid = new CustomXid(1)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)
    xaRes.commit(xid, false)

    try
      xaRes.commit(xid, false)
      fail("Commit is expected to fail with XAER_NOTA as xid was already committed")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_NOTA, "Commit call on already committed xid " + xid + " expects XAER_NOTA")
  }

  /**
   * Invoking commit on {@link Xid} committed by different connection.
   * That different connection could be for example transaction manager recovery.
   */
  xaFixture.test("commitByDifferentConnection") { _ =>
    val xid = new CustomXid(1)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)

    var secondDs: XADataSource = null
    try
      secondDs = new PGXADataSource()
      setupDataSource(secondDs.asInstanceOf[PGXADataSource])
      val secondXaRes = secondDs.getXAConnection().getXAResource()
      secondXaRes.recover(XAResource.TMSTARTRSCAN | XAResource.TMENDRSCAN)
      secondXaRes.commit(xid, false)
    finally
      if secondDs != null then secondDs.getXAConnection().close()

    try
      xaRes.commit(xid, false)
      fail("Commit is expected to fail with XAER_RMERR as somebody else already committed")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_RMERR, "Commit call on already committed xid " + xid + " expects XAER_RMERR")
  }

  /**
   * Invoking rollback on {@link Xid} rolled-back by different connection.
   * That different connection could be for example transaction manager recovery.
   */
  xaFixture.test("rollbackByDifferentConnection") { _ =>
    val xid = new CustomXid(1)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)

    var secondDs: XADataSource = null
    try
      secondDs = new PGXADataSource()
      setupDataSource(secondDs.asInstanceOf[PGXADataSource])
      val secondXaRes = secondDs.getXAConnection().getXAResource()
      secondXaRes.recover(XAResource.TMSTARTRSCAN | XAResource.TMENDRSCAN)
      secondXaRes.rollback(xid)
    finally
      if secondDs != null then secondDs.getXAConnection().close()

    try
      xaRes.rollback(xid)
      fail("Rollback is expected to fail with XAER_RMERR as somebody else already rolled-back")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_RMERR, "Rollback call on already rolled-back xid " + xid + " expects XAER_RMERR")
  }

  /**
   * One-phase commit of prepared {@link Xid} should throw exception.
   */
  xaFixture.test("onePhaseCommitOfPrepared") { _ =>
    val xid = new CustomXid(1)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)

    try
      xaRes.commit(xid, true)
      fail("One-phase commit is expected to fail with XAER_PROTO when called on prepared xid")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_PROTO, "One-phase commit of prepared xid " + xid + " expects XAER_PROTO")
  }

  /**
   * Invoking one-phase commit on already one-phase committed {@link Xid} causes
   * {@link XAException} being thrown with error code {@link XAException#XAER_NOTA}.
   */
  xaFixture.test("onePhaseCommittingCommittedXid") { _ =>
    val xid = new CustomXid(1)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.commit(xid, true)

    try
      xaRes.commit(xid, true)
      fail("One-phase commit is expected to fail with XAER_NOTA as xid was already committed")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_NOTA, "One-phase commit call on already committed xid " + xid + " expects XAER_NOTA")
  }

  /**
   * When unknown xid is tried to be prepared the expected {@link XAException#errorCode}
   * is {@link XAException#XAER_NOTA}.
   */
  xaFixture.test("prepareUnknownXid") { _ =>
    val xid = new CustomXid(1)
    try
      xaRes.prepare(xid)
      fail("Prepare is expected to fail with XAER_NOTA as used unknown xid")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_NOTA, "Prepare call on unknown xid " + xid + " expects XAER_NOTA")
  }

  /**
   * When unknown xid is tried to be committed the expected {@link XAException#errorCode}
   * is {@link XAException#XAER_NOTA}.
   */
  xaFixture.test("commitUnknownXid") { _ =>
    val xid = new CustomXid(1)
    val unknownXid = new CustomXid(42)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)
    try
      xaRes.commit(unknownXid, false)
      fail("Commit is expected to fail with XAER_NOTA as used unknown xid")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_NOTA, "Commit call on unknown xid " + unknownXid + " expects XAER_NOTA")
    finally xaRes.rollback(xid)
  }

  /**
   * When unknown xid is tried to be committed with one-phase commit optimization
   * the expected {@link XAException#errorCode} is {@link XAException#XAER_NOTA}.
   */
  xaFixture.test("onePhaseCommitUnknownXid") { _ =>
    val xid = new CustomXid(1)
    val unknownXid = new CustomXid(42)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    try
      xaRes.commit(unknownXid, true)
      fail("One-phase commit is expected to fail with XAER_NOTA as used unknown xid")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_NOTA, "Commit call on unknown xid " + unknownXid + " expects XAER_NOTA")
    finally xaRes.rollback(xid)
  }

  /**
   * When unknown xid is tried to be rolled-back the expected {@link XAException#errorCode}
   * is {@link XAException#XAER_NOTA}.
   */
  xaFixture.test("rollbackUnknownXid") { _ =>
    val xid = new CustomXid(1)
    val unknownXid = new CustomXid(42)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)
    try
      xaRes.rollback(unknownXid)
      fail("Rollback is expected to fail as used unknown xid")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_NOTA, "Commit call on unknown xid " + unknownXid + " expects XAER_NOTA")
    finally xaRes.rollback(xid)
  }

  /**
   * When trying to commit xid which was already removed by arbitrary action of database.
   * Resource manager can't expect state of the {@link Xid}.
   */
  xaFixture.test("databaseRemovesPreparedBeforeCommit") { _ =>
    val xid = new CustomXid(1)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)

    clearAllPrepared()

    try
      xaRes.commit(xid, false)
      fail("Commit is expected to fail as committed xid was removed before")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_RMERR, "Commit call on xid " + xid + " not known to DB expects XAER_RMERR")
  }

  /**
   * When trying to rollback xid which was already removed by arbitrary action of database.
   * Resource manager can't expect state of the {@link Xid}.
   */
  xaFixture.test("databaseRemovesPreparedBeforeRollback") { _ =>
    val xid = new CustomXid(1)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)

    clearAllPrepared()

    try
      xaRes.rollback(xid)
      fail("Rollback is expected to fail as committed xid was removed before")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_RMERR, "Rollback call on xid " + xid + " not known to DB expects XAER_RMERR")
  }

  /**
   * When trying to commit and connection issue happens then
   * {@link XAException} error code {@link XAException#XAER_RMFAIL} is expected.
   */
  xaFixture.test("networkIssueOnCommit") { _ =>
    val xid = new CustomXid(1)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)

    xaconn.close()

    try
      xaRes.commit(xid, false)
      fail("Commit is expected to fail as connection was closed")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_RMFAIL, "Commit call on closed connection expects XAER_RMFAIL")
  }

  /**
   * When trying to one-phase commit and connection issue happens then
   * {@link XAException} error code {@link XAException#XAER_RMFAIL} is expected.
   */
  xaFixture.test("networkIssueOnOnePhaseCommit") { _ =>
    val xid = new CustomXid(1)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)

    xaconn.close()

    try
      xaRes.commit(xid, true)
      fail("One-phase commit is expected to fail as connection was closed")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_RMFAIL, "One-phase commit call on closed connection expects XAER_RMFAIL")
  }

  /**
   * When trying to rollback and connection issue happens then
   * {@link XAException} error code {@link XAException#XAER_RMFAIL} is expected.
   */
  xaFixture.test("networkIssueOnRollback") { _ =>
    val xid = new CustomXid(1)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    xaRes.end(xid, XAResource.TMSUCCESS)
    xaRes.prepare(xid)

    xaconn.close()

    try
      xaRes.rollback(xid)
      fail("Rollback is expected to fail as connection was closed")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XAER_RMFAIL, "Rollback call on closed connection expects XAER_RMFAIL")
  }

  /**
   * When using deferred constraints a constraint violation can occur on prepare. This has to be
   * mapped to the correct XA Error Code
   */
  xaFixture.test("mappingOfConstraintViolations") { _ =>
    val xid = new CustomXid(1)
    xaRes.start(xid, XAResource.TMNOFLAGS)
    assertEquals(conn.createStatement().executeUpdate("SET CONSTRAINTS ALL DEFERRED"), 0)
    assertEquals(conn.createStatement().executeUpdate("INSERT INTO testxa3 VALUES (4)"), 1)
    xaRes.end(xid, XAResource.TMSUCCESS)

    try
      xaRes.prepare(xid)

      fail("Prepare is expected to fail as an integrity violation occurred")
    catch
      case xae: XAException =>
        assertEquals(xae.errorCode, XAException.XA_RBINTEGRITY, "Prepare call with deferred constraints violations expects XA_RBINTEGRITY")
  }

  /*
   * We don't support transaction interleaving. public void testInterleaving1() throws Exception {
   * Xid xid1 = new CustomXid(1); Xid xid2 = new CustomXid(2);
   *
   * xaRes.start(xid1, XAResource.TMNOFLAGS); conn.createStatement().executeUpdate(
   * "UPDATE testxa1 SET foo = 'ccc'"); xaRes.end(xid1, XAResource.TMSUCCESS);
   *
   * xaRes.start(xid2, XAResource.TMNOFLAGS); conn.createStatement().executeUpdate(
   * "UPDATE testxa2 SET foo = 'bbb'");
   *
   * xaRes.commit(xid1, true);
   *
   * xaRes.end(xid2, XAResource.TMSUCCESS);
   *
   * xaRes.commit(xid2, true);
   *
   * } public void testInterleaving2() throws Exception { Xid xid1 = new CustomXid(1); Xid xid2 =
   * new CustomXid(2); Xid xid3 = new CustomXid(3);
   *
   * xaRes.start(xid1, XAResource.TMNOFLAGS); conn.createStatement().executeUpdate(
   * "UPDATE testxa1 SET foo = 'aa'"); xaRes.end(xid1, XAResource.TMSUCCESS);
   *
   * xaRes.start(xid2, XAResource.TMNOFLAGS); conn.createStatement().executeUpdate(
   * "UPDATE testxa2 SET foo = 'bb'"); xaRes.end(xid2, XAResource.TMSUCCESS);
   *
   * xaRes.start(xid3, XAResource.TMNOFLAGS); conn.createStatement().executeUpdate(
   * "UPDATE testxa3 SET foo = 'cc'"); xaRes.end(xid3, XAResource.TMSUCCESS);
   *
   * xaRes.commit(xid1, true); xaRes.commit(xid2, true); xaRes.commit(xid3, true); }
   */

object XADataSourceTests:

  private def isPreparedTransactionEnabled(connection: Connection): Boolean =
    val stmt = connection.createStatement()
    val rs = stmt.executeQuery("SHOW max_prepared_transactions")
    rs.next()
    val mpt = rs.getInt(1)
    rs.close()
    stmt.close()
    mpt > 0

  /**
   * Get the time the current transaction was started from the server.
   *
   * <p>This can be used to check that transaction doesn't get committed/ rolled back inadvertently, by
   * calling this once before and after the suspected piece of code, and check that they match. It's
   * a bit iffy, conceivably you might get the same timestamp anyway if the suspected piece of code
   * runs fast enough, and/or the server clock is very coarse grained. But it'll do for testing
   * purposes.</p>
   */
  private def getTransactionTimestamp(conn: Connection): Timestamp =
    val rs = conn.createStatement().executeQuery("SELECT now()")
    rs.next()
    rs.getTimestamp(1)

  object CustomXid:
    private val rand: Random = new Random(System.currentTimeMillis())

  class CustomXid(i: Int) extends Xid:
    val gtrid: Array[Byte] = new Array[Byte](Xid.MAXGTRIDSIZE)
    val bqual: Array[Byte] = new Array[Byte](Xid.MAXBQUALSIZE)

    CustomXid.rand.nextBytes(gtrid)
    gtrid(0) = i.toByte
    gtrid(1) = i.toByte
    gtrid(2) = i.toByte
    gtrid(3) = i.toByte
    gtrid(4) = i.toByte
    bqual(0) = 4
    bqual(1) = 5
    bqual(2) = 6

    override def getFormatId(): Int = 0

    override def getGlobalTransactionId(): Array[Byte] = gtrid

    override def getBranchQualifier(): Array[Byte] = bqual

    override def equals(o: Any): Boolean =
      o match
        case other: Xid =>
          if other.getFormatId() != this.getFormatId() then false
          else if !Arrays.equals(other.getBranchQualifier(), this.getBranchQualifier()) then false
          else Arrays.equals(other.getGlobalTransactionId(), this.getGlobalTransactionId())
        case _ => false

    override def hashCode(): Int =
      val prime = 31
      var result = 1
      result = prime * result + Arrays.hashCode(getBranchQualifier())
      result = prime * result + getFormatId()
      result = prime * result + Arrays.hashCode(getGlobalTransactionId())
      result
