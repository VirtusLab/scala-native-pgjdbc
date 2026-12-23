/*
 * Copyright (c) 2019, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.util.Properties
import org.postgresql.PGProperty
import org.postgresql.core.ServerVersion
import org.postgresql.jdbc.EscapeSyntaxCallMode
import org.postgresql.util.PSQLState

/** Ported from pgjdbc's ProcedureTransactionTest.java. */
class ProcedureTransactionTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  val fixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val props = new Properties()
      PGProperty.ESCAPE_SYNTAX_CALL_MODE.set(props, EscapeSyntaxCallMode.CALL_IF_NO_RETURN.value())
      val con = TestUtil.openDB(props)
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v11),
        "Procedures require PostgreSQL 11+")
      TestUtil.assumeCallableStatementsSupported(con)
      val stmt = con.createStatement()
      stmt.execute("create temp table proc_test ( some_val bigint )")
      stmt.execute(
        "CREATE OR REPLACE PROCEDURE mycommitproc(a INOUT bigint) AS 'BEGIN INSERT INTO proc_test values(a); commit; END;' LANGUAGE plpgsql")
      stmt.execute(
        "CREATE OR REPLACE PROCEDURE myrollbackproc(a INOUT bigint) AS 'BEGIN INSERT INTO proc_test values(a); rollback; END;' LANGUAGE plpgsql")
      stmt.execute(
        "CREATE OR REPLACE PROCEDURE mynotxnproc(a INOUT bigint) AS 'BEGIN INSERT INTO proc_test values(a); END;' LANGUAGE plpgsql")
      stmt.close()
      con
    ,
    teardown = con =>
      val stmt = con.createStatement()
      stmt.execute("drop procedure mycommitproc(a INOUT bigint)")
      stmt.execute("drop procedure myrollbackproc(a INOUT bigint)")
      stmt.execute("drop procedure mynotxnproc(a INOUT bigint)")
      stmt.execute("drop table proc_test")
      stmt.close()
      con.close()
  )

  fixture.test("testProcWithNoTxnControl") { con =>
    val cs = con.prepareCall("call mynotxnproc(?)")
    val v = 1
    cs.setInt(1, v)
    cs.execute()
    TestUtil.closeQuietly(cs)

    val cs2 = con.prepareCall("select some_val from proc_test where some_val = ?")
    cs2.setInt(1, v)
    val rs = cs2.executeQuery()
    assert(rs.next())
    assertEquals(rs.getInt(1), v)
    TestUtil.closeQuietly(rs)
    TestUtil.closeQuietly(cs2)
  }

  fixture.test("testProcWithCommitInside") { con =>
    val cs = con.prepareCall("call mycommitproc(?)")
    val v = 2
    cs.setInt(1, v)
    cs.execute()
    TestUtil.closeQuietly(cs)

    val cs2 = con.prepareCall("select some_val from proc_test where some_val = ?")
    cs2.setInt(1, v)
    val rs = cs2.executeQuery()
    assert(rs.next())
    assertEquals(rs.getInt(1), v)
    TestUtil.closeQuietly(rs)
    TestUtil.closeQuietly(cs2)
  }

  fixture.test("testProcWithRollbackInside") { con =>
    val cs = con.prepareCall("call myrollbackproc(?)")
    val v = 3
    cs.setInt(1, v)
    cs.execute()
    TestUtil.closeQuietly(cs)

    val cs2 = con.prepareCall("select some_val from proc_test where some_val = ?")
    cs2.setInt(1, v)
    val rs = cs2.executeQuery()
    assert(!rs.next())
    TestUtil.closeQuietly(rs)
    TestUtil.closeQuietly(cs2)
  }

  fixture.test("testProcAutoCommitTrue") { con =>
    con.setAutoCommit(true)
    val cs = con.prepareCall("call mycommitproc(?)")
    val v = 4
    cs.setInt(1, v)
    cs.execute()
    TestUtil.closeQuietly(cs)

    val cs2 = con.prepareCall("select some_val from proc_test where some_val = ?")
    cs2.setInt(1, v)
    val rs = cs2.executeQuery()
    assert(rs.next())
    assertEquals(rs.getInt(1), v)
    TestUtil.closeQuietly(rs)
    TestUtil.closeQuietly(cs2)
  }

  fixture.test("testProcAutoCommitFalse") { con =>
    con.setAutoCommit(false)
    try
      val cs = con.prepareCall("call mycommitproc(?)")
      val v = 5
      cs.setInt(1, v)
      cs.execute()
      TestUtil.closeQuietly(cs)
      fail("Should throw an exception")
    catch
      case ex: SQLException =>
        assert(
          ex.getSQLState().equalsIgnoreCase(PSQLState.INVALID_TRANSACTION_TERMINATION.getState()),
          s"Expected INVALID_TRANSACTION_TERMINATION, got ${ex.getSQLState()}"
        )
        con.rollback()
  }

end ProcedureTransactionTests
