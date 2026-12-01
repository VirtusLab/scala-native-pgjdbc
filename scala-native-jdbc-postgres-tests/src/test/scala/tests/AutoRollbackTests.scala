/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, PreparedStatement, ResultSet, SQLException, Statement}
import java.util.Properties
import java.util.concurrent.atomic.AtomicInteger

import org.postgresql.{PGConnection, PGProperty}
import org.postgresql.core.{BaseConnection, ServerVersion, TransactionState}
import org.postgresql.jdbc.{AutoSave, PgConnection, PreferQueryMode}
import org.postgresql.util.PSQLState

/**
 * Ported from pgjdbc's AutoRollbackTest.java.
 * Parameterized across AutoSave, CleanSavePoint, AutoCommit, FailMode,
 * ContinueMode, flushCacheOnDeallocate, trans, TestStatement, ReturnColumns.
 */
class AutoRollbackTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  private val counter = new AtomicInteger()

  enum CleanSavePoint:
    case TRUE, FALSE

  enum FailMode:
    case SELECT, ALTER, DEALLOCATE, DISCARD, INSERT_BATCH

  enum ReturnColumns(val cols: String):
    case EXACT extends ReturnColumns("a, str")
    case STAR extends ReturnColumns("*")

  enum TestStatement(val sql: String, val rowsInserted: Int):
    case SELECT extends TestStatement("select ${cols} from rollbacktest", 0)
    case WITH_INSERT_SELECT extends TestStatement(
      "with x as (insert into rollbacktest(a, str) values(43, 'abc') returning ${cols})" +
        "select * from x", 1)

    def getSql(cols: ReturnColumns): String = sql.replace("${cols}", cols.cols)

  private val DEALLOCATES = Set(FailMode.DEALLOCATE, FailMode.DISCARD)
  private val TRANS_KILLERS = Set(FailMode.SELECT, FailMode.INSERT_BATCH)

  enum ContinueMode:
    case COMMIT, IS_VALID, SELECT

  enum AutoCommit:
    case YES, NO

  case class Params(
    autoSave: AutoSave,
    cleanSavePoint: CleanSavePoint,
    autoCommit: AutoCommit,
    failMode: FailMode,
    continueMode: ContinueMode,
    flushCacheOnDeallocate: Boolean,
    trans: Boolean,
    testSql: TestStatement,
    cols: ReturnColumns
  ):
    override def toString: String =
      s"autoSave=$autoSave, cleanSP=$cleanSavePoint, autoCommit=$autoCommit, " +
        s"fail=$failMode, continue=$continueMode, flushCache=$flushCacheOnDeallocate, " +
        s"trans=$trans, sql=$testSql, cols=$cols"

  private val allParams: List[Params] =
    val result = scala.collection.mutable.ListBuffer[Params]()
    for
      autoSave <- AutoSave.values
      cleanSavePoint <- CleanSavePoint.values
      autoCommit <- AutoCommit.values
      failMode <- FailMode.values
      if !(failMode == FailMode.DISCARD && autoCommit == AutoCommit.NO)
      continueMode <- ContinueMode.values
      if !(failMode == FailMode.ALTER && continueMode != ContinueMode.SELECT)
      flushCacheOnDeallocate <- List(true, false)
      if flushCacheOnDeallocate || DEALLOCATES.contains(failMode)
      trans <- List(true, false)
      if !(trans && (continueMode == ContinueMode.COMMIT || autoCommit != AutoCommit.NO))
      testSql <- TestStatement.values
      cols <- ReturnColumns.values
    do
      result += Params(autoSave, cleanSavePoint, autoCommit, failMode, continueMode,
        flushCacheOnDeallocate, trans, testSql, cols)
    result.toList

  private def openConnection(params: Params): Connection =
    val props = new Properties()
    PGProperty.AUTOSAVE.set(props, params.autoSave.value())
    PGProperty.CLEANUP_SAVEPOINTS.set(props, params.cleanSavePoint.toString)
    PGProperty.PREPARE_THRESHOLD.set(props, 1)
    TestUtil.openDB(props)

  private def assertRows(con: Connection, tableName: String, nrows: Int): Unit =
    val st = con.createStatement()
    val rs = st.executeQuery(s"select count(*) from $tableName")
    rs.next()
    assertEquals(rs.getInt(1), nrows, s"Table $tableName")
    rs.close()
    st.close()

  private def doCommit(con: Connection, autoCommit: AutoCommit): Unit =
    if con.getAutoCommit() then
      con.setAutoCommit(false)
      val st = con.createStatement()
      st.executeUpdate(
        s"insert into rollbacktest(a, str) values (42, '${System.currentTimeMillis()},${counter.getAndIncrement()}')")
      st.close()
    con.commit()
    con.setAutoCommit(autoCommit == AutoCommit.YES)

  private def executeSqlSuccess(con: Connection, params: Params): Unit =
    if params.autoCommit == AutoCommit.YES then
      () // in autocommit everything should just work
    else if TRANS_KILLERS.contains(params.failMode) then
      if params.autoSave != AutoSave.ALWAYS then
        fail(s"autosave= ${params.autoSave} != ALWAYS, thus the transaction should be killed")
    else if DEALLOCATES.contains(params.failMode) then
      if params.autoSave == AutoSave.NEVER && !params.flushCacheOnDeallocate
        && con.unwrap(classOf[PGConnection]).getPreferQueryMode() != PreferQueryMode.SIMPLE then
        fail("flushCacheOnDeallocate == false, thus DEALLOCATE ALL should kill the transaction")
    else if params.failMode == FailMode.ALTER then
      if params.autoSave == AutoSave.NEVER
        && con.unwrap(classOf[PGConnection]).getPreferQueryMode() != PreferQueryMode.SIMPLE
        && params.cols == ReturnColumns.STAR then
        fail("autosave=NEVER, thus the transaction should be killed")
    else
      fail("It is not specified why the test should pass, thus marking a failure")

  private def runTest(params: Params): Unit =
    val con = openConnection(params)
    try
      if params.testSql == TestStatement.WITH_INSERT_SELECT then
        assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_1),
          "WITH_INSERT_SELECT requires server >= 9.1")
      assume(params.failMode != FailMode.DEALLOCATE || TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_3),
        "DEALLOCATE ALL requires PostgreSQL 8.3+")
      assume(params.failMode != FailMode.DISCARD || TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_3),
        "DISCARD ALL requires PostgreSQL 8.3+")
      assume(params.failMode != FailMode.ALTER || TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_3),
        "Plan invalidation on table redefinition requires PostgreSQL 8.3+")

      TestUtil.createTable(con, "rollbacktest", "a int, str text")
      con.setAutoCommit(params.autoCommit == AutoCommit.YES)
      val baseConnection = con.unwrap(classOf[BaseConnection])
      baseConnection.setFlushCacheOnDeallocate(params.flushCacheOnDeallocate)

      if params.continueMode == ContinueMode.IS_VALID then
        con.isValid(4)
      else if params.continueMode == ContinueMode.COMMIT then
        doCommit(con, params.autoCommit)
      else if params.continueMode == ContinueMode.SELECT then
        assertRows(con, "rollbacktest", 0)

      val statement = con.createStatement()
      statement.executeUpdate("insert into rollbacktest(a, str) values (0, 'test')")
      var rowsExpected = 1

      val ps = con.prepareStatement(params.testSql.getSql(params.cols))
      ps.executeQuery().close()
      rowsExpected += params.testSql.rowsInserted

      if params.trans then
        statement.executeUpdate("update rollbacktest set a=a")

      params.failMode match
        case FailMode.SELECT =>
          try
            statement.execute("select 1/0")
            fail("select 1/0 should fail")
          catch
            case e: SQLException =>
              assertEquals(e.getSQLState(), PSQLState.DIVISION_BY_ZERO.getState(),
                "division by zero expected")
        case FailMode.DEALLOCATE =>
          statement.executeUpdate("DEALLOCATE ALL")
        case FailMode.DISCARD =>
          statement.executeUpdate("DISCARD ALL")
        case FailMode.ALTER =>
          statement.executeUpdate("alter table rollbacktest add q int")
        case FailMode.INSERT_BATCH =>
          try
            statement.addBatch("insert into rollbacktest(a, str) values (1/0, 'test')")
            statement.executeBatch()
            fail("select 1/0 should fail")
          catch
            case e: SQLException =>
              assertEquals(e.getSQLState(), PSQLState.DIVISION_BY_ZERO.getState(),
                "division by zero expected")

      val pgConnection = con.unwrap(classOf[PgConnection])
      if params.autoSave == AutoSave.ALWAYS then
        assertNotEquals(pgConnection.getTransactionState(), TransactionState.FAILED,
          "In AutoSave.ALWAYS, transaction should not fail")
      if params.autoCommit == AutoCommit.NO then
        assertNotEquals(pgConnection.getTransactionState(), TransactionState.IDLE,
          "AutoCommit == NO, thus transaction should be active (open or failed)")
      statement.close()

      params.continueMode match
        case ContinueMode.COMMIT =>
          try
            doCommit(con, params.autoCommit)
          catch
            case e: SQLException =>
              if !params.flushCacheOnDeallocate && DEALLOCATES.contains(params.failMode)
                && params.autoSave == AutoSave.NEVER then
                assertEquals(
                  e.getSQLState(),
                  PSQLState.INVALID_SQL_STATEMENT_NAME.getState(),
                  s"flushCacheOnDeallocate is disabled, thus ${params.failMode} should cause " +
                    s"'prepared statement does not exist' error message is ${e.getMessage()}")
                return
              throw e
          return

        case ContinueMode.IS_VALID =>
          assert(con.isValid(4),
            "Connection.isValid should return true unless the connection is closed" +
              " as .isValid should use simple queries only which should not fail in face of prepared statement failures")
          return

        case ContinueMode.SELECT => ()

      try
        ps.executeQuery().close()
        rowsExpected += params.testSql.rowsInserted
        executeSqlSuccess(con, params)
      catch
        case e: SQLException =>
          if params.autoSave != AutoSave.ALWAYS && TRANS_KILLERS.contains(params.failMode) && params.autoCommit == AutoCommit.NO then
            assertEquals(e.getSQLState(), PSQLState.IN_FAILED_SQL_TRANSACTION.getState(),
              s"AutoSave==${params.autoSave}, thus statements should fail with 'current transaction is aborted...', " +
                s" error message is ${e.getMessage()}")
            return

          if params.autoSave == AutoSave.NEVER && params.autoCommit == AutoCommit.NO then
            if DEALLOCATES.contains(params.failMode) && !params.flushCacheOnDeallocate then
              assertEquals(e.getSQLState(), PSQLState.INVALID_SQL_STATEMENT_NAME.getState(),
                s"flushCacheOnDeallocate is disabled, thus ${params.failMode} should cause 'prepared statement does not exist'" +
                  s" error message is ${e.getMessage()}")
            else if params.failMode == FailMode.ALTER then
              assertEquals(e.getSQLState(), PSQLState.NOT_IMPLEMENTED.getState(),
                s"AutoSave==NEVER, autocommit=NO, thus ALTER TABLE causes SELECT * to fail with " +
                  s"'cached plan must not change result type', error message is ${e.getMessage()}")
            else
              throw e
          else
            throw e

      try
        assertRows(con, "rollbacktest", rowsExpected)
        executeSqlSuccess(con, params)
      catch
        case e: SQLException =>
          if params.autoSave == AutoSave.NEVER && params.autoCommit == AutoCommit.NO then
            if (DEALLOCATES.contains(params.failMode) && !params.flushCacheOnDeallocate)
              || params.failMode == FailMode.ALTER then
              assertEquals(e.getSQLState(), PSQLState.IN_FAILED_SQL_TRANSACTION.getState(),
                s"AutoSave==NEVER, thus statements should fail with 'current transaction is aborted...', " +
                  s" error message is ${e.getMessage()}")
          else
            throw e
    finally
      try
        con.setAutoCommit(true)
        TestUtil.dropTable(con, "rollbacktest")
      catch
        case e: Exception => e.printStackTrace()
      TestUtil.closeDB(con)

  for params <- allParams do
    test(s"autoRollback ($params)") {
      runTest(params)
    }

end AutoRollbackTests
