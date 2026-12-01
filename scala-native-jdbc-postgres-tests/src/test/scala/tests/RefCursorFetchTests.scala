/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{CallableStatement, Connection, ResultSet, SQLException, Types}
import java.util.Properties

import org.postgresql.PGProperty
import org.postgresql.core.ServerVersion

/** Ported from pgjdbc's jdbc2/RefCursorFetchTest.java. */
class RefCursorFetchTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(120, "s")

  enum AutoCommit:
    case YES, NO

  case class Params(
      binaryMode: BinaryMode,
      numRows: Int,
      defaultFetchSize: Option[Int],
      statementFetchSize: Option[Int],
      resultSetFetchSize: Option[Int],
      autoCommit: AutoCommit,
      commitAfterExecute: Boolean
  ):
    override def toString: String =
      s"binary=$binaryMode, rows=$numRows, defaultFetch=$defaultFetchSize, " +
        s"stmtFetch=$statementFetchSize, rsFetch=$resultSetFetchSize, " +
        s"autoCommit=$autoCommit, commitAfterExec=$commitAfterExecute"

  private val allParams: List[Params] =
    for
      binaryMode <- BinaryMode.values.toList
      numRows <- List(0, 10, 101)
      defaultFetchSize <- List(None, Some(0), Some(9), Some(50))
      autoCommit <- AutoCommit.values.toList
      commitAfterExecute <- List(true, false)
      resultSetFetchSize <- List(None, Some(0), Some(9), Some(50))
      statementFetchSize <- List(None, Some(0), Some(9), Some(50))
    yield Params(binaryMode, numRows, defaultFetchSize, statementFetchSize, resultSetFetchSize, autoCommit, commitAfterExecute)

  // One-time setup: create the table and function, insert rows
  override def beforeAll(): Unit =
    val con = TestUtil.openDB()
    try
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0),
        "Requires PostgreSQL >= 9.0")
      TestUtil.assumeCallableStatementsSupported(con)
      TestUtil.createTable(con, "test_blob", "content bytea")
      TestUtil.execute(con, "")
      TestUtil.execute(con,
        "--create function to read data\n"
          + "CREATE OR REPLACE FUNCTION test_blob(p_cur OUT REFCURSOR, p_limit int4) AS $body$\n"
          + "BEGIN\n"
          + "OPEN p_cur FOR SELECT content FROM test_blob LIMIT p_limit;\n"
          + "END;\n"
          + "$body$ LANGUAGE plpgsql STABLE")
      TestUtil.execute(con,
        "--generate 101 rows with 4096 bytes:\n"
          + "insert into test_blob\n"
          + "select(select decode(string_agg(lpad(to_hex(width_bucket(random(), 0, 1, 256) - 1), 2, '0'), ''), 'hex')"
          + " FROM generate_series(1, 4096))\n"
          + "from generate_series (1, 200)")
    finally
      con.close()

  override def afterAll(): Unit =
    val con = TestUtil.openDB()
    try
      TestUtil.dropTable(con, "test_blob")
      TestUtil.execute(con, "DROP FUNCTION IF EXISTS test_blob(REFCURSOR, int4) CASCADE")
    finally
      con.close()

  private def fixture(params: Params) = FunFixture[Connection](
    setup = _ =>
      val props = params.binaryMode.connProps
      params.defaultFetchSize.foreach { fs =>
        PGProperty.DEFAULT_ROW_FETCH_SIZE.set(props, fs)
      }
      val c = TestUtil.openDB(props)
      c.setAutoCommit(params.autoCommit == AutoCommit.YES)
      c,
    teardown = c =>
      try
        if !c.getAutoCommit() then c.rollback()
        c.setAutoCommit(true)
      catch case _: SQLException => ()
      TestUtil.closeDB(c)
  )

  // --- fetchAllRows ---
  for params <- allParams do
    fixture(params).test(s"fetchAllRows ($params)") { con =>
      var cnt = 0
      val call = con.prepareCall("{? = call test_blob(?)}")
      try
        con.setAutoCommit(false) // ref cursors only work if auto commit is off
        params.statementFetchSize.foreach(call.setFetchSize(_))
        call.registerOutParameter(1, Types.REF_CURSOR)
        call.setInt(2, params.numRows)
        call.execute()
        if params.commitAfterExecute then
          if params.autoCommit == AutoCommit.NO then
            con.commit()
          else
            con.setAutoCommit(false)
            con.setAutoCommit(true)
        val rs = call.getObject(1).asInstanceOf[ResultSet]
        try
          params.resultSetFetchSize.foreach(rs.setFetchSize(_))
          while rs.next() do
            cnt += 1
          assertEquals(cnt, params.numRows, "number of rows from test_blob(...) call")
        catch
          case e: SQLException =>
            if params.commitAfterExecute && "34000" == e.getSQLState then
              // Transaction commit closes refcursor, so the fetch call is expected to fail
              val fetchSize = params.defaultFetchSize
              val expectedRows =
                if fetchSize.isDefined && fetchSize.get != 0 then Math.min(fetchSize.get, params.numRows)
                else params.numRows
              assertEquals(cnt, expectedRows,
                s"The transaction was committed before processing the results,"
                  + s" so expecting ResultSet to buffer fetchSize=$fetchSize rows out of "
                  + params.numRows)
            else
              throw e
        finally
          rs.close()
      finally
        call.close()
    }
