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

/**
 * Ported from pgjdbc's jdbc3/EscapeSyntaxCallModeBaseTest.java,
 * EscapeSyntaxCallModeCallIfNoReturnTest.java,
 * EscapeSyntaxCallModeCallTest.java, and
 * EscapeSyntaxCallModeSelectTest.java.
 *
 * Tests the escapeSyntaxCallMode connection property with all three modes:
 * CALL_IF_NO_RETURN, CALL, and SELECT.
 */
class EscapeSyntaxCallModeTests extends munit.FunSuite:

  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  case class ModeConfig(
    mode: EscapeSyntaxCallMode,
    label: String
  )

  val modes = List(
    ModeConfig(EscapeSyntaxCallMode.CALL_IF_NO_RETURN, "callIfNoReturn"),
    ModeConfig(EscapeSyntaxCallMode.CALL, "call"),
    ModeConfig(EscapeSyntaxCallMode.SELECT, "select")
  )

  def modeFixture(mode: EscapeSyntaxCallMode): FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val props = new Properties()
      PGProperty.ESCAPE_SYNTAX_CALL_MODE.set(props, mode.value())
      val con = TestUtil.openDB(props)
      val stmt = con.createStatement()
      stmt.execute(
        "CREATE OR REPLACE FUNCTION myiofunc(a INOUT int, b OUT int) AS 'BEGIN b := a; a := 1; END;' LANGUAGE plpgsql"
      )
      stmt.execute(
        "CREATE OR REPLACE FUNCTION mysumfunc(a int, b int) returns int AS 'BEGIN return a + b; END;' LANGUAGE plpgsql"
      )
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v11) then
        stmt.execute(
          "CREATE OR REPLACE PROCEDURE myioproc(a INOUT int, b INOUT int) AS 'BEGIN b := a; a := 1; END;' LANGUAGE plpgsql"
        )
      stmt.close()
      con
    ,
    teardown = con =>
      val stmt = con.createStatement()
      stmt.execute("DROP FUNCTION myiofunc(a INOUT int, b OUT int)")
      stmt.execute("DROP FUNCTION mysumfunc(a int, b int)")
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v11) then
        stmt.execute("DROP PROCEDURE myioproc(a INOUT int, b INOUT int)")
      stmt.close()
      con.close()
  )

  // --- CALL_IF_NO_RETURN mode ---

  modeFixture(EscapeSyntaxCallMode.CALL_IF_NO_RETURN).test(
    "callIfNoReturn - testInvokeFunction"
  ) { con =>
    // escapeSyntaxCallMode=callIfNoReturn will cause a CALL statement to be used for the JDBC escape call
    // syntax used below (since no return parameter is specified). "myiofunc" is a function, so the
    // attempted invocation should fail.
    val expected = PSQLState.WRONG_OBJECT_TYPE
    TestUtil.assumeCallableStatementsSupported(con)
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v11))

    val cs = con.prepareCall("{ call myiofunc(?,?) }")
    cs.registerOutParameter(1, Types.INTEGER)
    cs.registerOutParameter(2, Types.INTEGER)
    cs.setInt(1, 10)
    try
      cs.execute()
      fail("Should throw an exception")
    catch
      case ex: SQLException =>
        assertEquals(ex.getSQLState(), expected.getState())
  }

  modeFixture(EscapeSyntaxCallMode.CALL_IF_NO_RETURN).test(
    "callIfNoReturn - testInvokeFunctionHavingReturnParameter"
  ) { con =>
    // escapeSyntaxCallMode=callIfNoReturn will cause a SELECT statement to be used for the JDBC escape call
    // syntax used below (since a return parameter is specified). "mysumfunc" is a function, so the
    // invocation should succeed.
    TestUtil.assumeCallableStatementsSupported(con)
    val cs = con.prepareCall("{ ? = call mysumfunc(?,?) }")
    cs.registerOutParameter(1, Types.INTEGER)
    cs.setInt(2, 10)
    cs.setInt(3, 20)
    cs.execute()
    val ret = cs.getInt(1)
    assertEquals(ret, 30, "mysumproc(10,20)")
  }

  modeFixture(EscapeSyntaxCallMode.CALL_IF_NO_RETURN).test(
    "callIfNoReturn - testInvokeProcedure"
  ) { con =>
    // escapeSyntaxCallMode=callIfNoReturn will cause a CALL statement to be used for the JDBC escape call
    // syntax used below (since there is no return parameter specified). "myioproc" is a procedure, so the
    // invocation should succeed.
    TestUtil.assumeCallableStatementsSupported(con)
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v11))
    val cs = con.prepareCall("{call myioproc(?,?)}")
    cs.registerOutParameter(1, Types.INTEGER)
    cs.registerOutParameter(2, Types.INTEGER)
    cs.setInt(1, 10)
    cs.setInt(2, 20)
    cs.execute()
    // Expected output: a==1 (param 1), b==10 (param 2)
    val a = cs.getInt(1)
    val b = cs.getInt(2)
    assert(a == 1 && b == 10, s"Expected myioproc() to return output parameter values 1,10 but returned $a,$b")
  }

  // --- CALL mode ---

  modeFixture(EscapeSyntaxCallMode.CALL).test(
    "call - testInvokeFunction"
  ) { con =>
    // escapeSyntaxCallMode=call will cause a CALL statement to be used for the JDBC escape call
    // syntax used below. "myiofunc" is a function, so the attempted invocation should fail.
    val expected = PSQLState.WRONG_OBJECT_TYPE
    TestUtil.assumeCallableStatementsSupported(con)
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v11))

    val cs = con.prepareCall("{ call myiofunc(?,?) }")
    cs.registerOutParameter(1, Types.INTEGER)
    cs.registerOutParameter(2, Types.INTEGER)
    cs.setInt(1, 10)
    try
      cs.execute()
      fail("Should throw an exception")
    catch
      case ex: SQLException =>
        assertEquals(ex.getSQLState(), expected.getState())
  }

  modeFixture(EscapeSyntaxCallMode.CALL).test(
    "call - testInvokeFunctionHavingReturnParameter"
  ) { con =>
    // escapeSyntaxCallMode=call will cause a CALL statement to be used for the JDBC escape call
    // syntax used below. "mysumfunc" is a function, so the attempted invocation should fail.

    // version 14 changes this to undefined function
    var expected = PSQLState.WRONG_OBJECT_TYPE

    if TestUtil.haveMinimumServerVersion(con, ServerVersion.v14) then
      expected = PSQLState.UNDEFINED_FUNCTION

    TestUtil.assumeCallableStatementsSupported(con)
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v11))
    val cs = con.prepareCall("{ ? = call mysumfunc(?,?) }")
    cs.registerOutParameter(1, Types.INTEGER)
    cs.setInt(2, 10)
    cs.setInt(3, 20)
    try
      cs.execute()
      fail("Should throw an exception")
    catch
      case ex: SQLException =>
        assertEquals(ex.getSQLState(), expected.getState())
  }

  modeFixture(EscapeSyntaxCallMode.CALL).test(
    "call - testInvokeProcedure"
  ) { con =>
    // escapeSyntaxCallMode=call will cause a CALL statement to be used for the JDBC escape call
    // syntax used below. "myioproc" is a procedure, so the invocation should succeed.
    TestUtil.assumeCallableStatementsSupported(con)
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v11))
    val cs = con.prepareCall("{call myioproc(?,?)}")
    cs.registerOutParameter(1, Types.INTEGER)
    cs.registerOutParameter(2, Types.INTEGER)
    cs.setInt(1, 10)
    cs.setInt(2, 20)
    cs.execute()
    // Expected output: a==1 (param 1), b==10 (param 2)
    val a = cs.getInt(1)
    val b = cs.getInt(2)
    assert(a == 1 && b == 10, s"Expected myioproc() to return output parameter values 1,10 but returned $a,$b")
  }

  // --- SELECT mode ---

  modeFixture(EscapeSyntaxCallMode.SELECT).test(
    "select - testInvokeFunction"
  ) { con =>
    // escapeSyntaxCallMode=select will cause a SELECT statement to be used for the JDBC escape call
    // syntax used below. "myiofunc" is a function, so the invocation should succeed.
    TestUtil.assumeCallableStatementsSupported(con)
    val cs = con.prepareCall("{ call myiofunc(?,?) }")
    cs.registerOutParameter(1, Types.INTEGER)
    cs.registerOutParameter(2, Types.INTEGER)
    cs.setInt(1, 10)
    cs.execute()
    // Expected output: a==1 (param 1), b==10 (param 2)
    val a = cs.getInt(1)
    val b = cs.getInt(2)
    assert(a == 1 && b == 10, s"Expected myiofunc() to return output parameter values 1,10 but returned $a,$b")
  }

  modeFixture(EscapeSyntaxCallMode.SELECT).test(
    "select - testInvokeFunctionHavingReturnParameter"
  ) { con =>
    // escapeSyntaxCallMode=select will cause a SELECT statement to be used for the JDBC escape call
    // syntax used below. "mysumfunc" is a function, so the invocation should succeed.
    TestUtil.assumeCallableStatementsSupported(con)
    val cs = con.prepareCall("{ ? = call mysumfunc(?,?) }")
    cs.registerOutParameter(1, Types.INTEGER)
    cs.setInt(2, 10)
    cs.setInt(3, 20)
    cs.execute()
    val ret = cs.getInt(1)
    assertEquals(ret, 30, "mysumfunc(10,20)")
  }

  modeFixture(EscapeSyntaxCallMode.SELECT).test(
    "select - testInvokeProcedure"
  ) { con =>
    // escapeSyntaxCallMode=select will cause a SELECT statement to be used for the JDBC escape call
    // syntax used below. "myioproc" is a procedure, so the attempted invocation should fail.
    TestUtil.assumeCallableStatementsSupported(con)
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v11))
    val cs = con.prepareCall("{call myioproc(?,?)}")
    cs.registerOutParameter(1, Types.INTEGER)
    cs.registerOutParameter(2, Types.INTEGER)
    cs.setInt(1, 10)
    cs.setInt(2, 20)
    try
      cs.execute()
      fail("Should throw an exception")
    catch
      case ex: SQLException =>
        assertEquals(ex.getSQLState(), PSQLState.WRONG_OBJECT_TYPE.getState())
  }
