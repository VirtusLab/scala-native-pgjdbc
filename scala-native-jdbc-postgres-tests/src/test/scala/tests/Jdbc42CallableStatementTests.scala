/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.util.Collections

/**
 * Ported from pgjdbc's jdbc42/Jdbc42CallableStatementTest.java.
 * Tests for JDBC 4.2 features in CallableStatement.
 */
class Jdbc42CallableStatementTests extends munit.FunSuite:

  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  override def beforeAll(): Unit =
    val con = TestUtil.openDB()
    try TestUtil.assumeCallableStatementsSupported(con)
    finally con.close()

  val func = "{ ? = call "
  val pkgName = "testspg__"

  val connFixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val con = TestUtil.openDB()
      val stmt = con.createStatement()
      try
        stmt.execute(
          "CREATE OR REPLACE FUNCTION testspg__getResultSetWithoutArg() "
            + "RETURNS refcursor AS '  "
            + "declare ref refcursor;"
            + "begin OPEN ref FOR SELECT 1; RETURN ref; end; ' LANGUAGE plpgsql;")
      finally stmt.close()
      con
    ,
    teardown = con =>
      val stmt = con.createStatement()
      try stmt.execute("drop FUNCTION testspg__getResultSetWithoutArg ();")
      finally
        stmt.close()
        TestUtil.closeDB(con)
  )

  connFixture.test("testGetResultSetWithoutArg") { con =>
    val call = con.prepareCall(func + pkgName + "getResultSetWithoutArg () }")
    try
      con.setAutoCommit(false) // ref cursors only work if auto commit is off
      call.registerOutParameter(1, Types.REF_CURSOR)
      call.execute()
      val values = new java.util.ArrayList[Int](1)
      val rs = call.getObject(1, classOf[ResultSet])
      try
        while rs.next() do
          values.add(rs.getInt(1))
      finally rs.close()
      assertEquals(values, Collections.singletonList(1))
    finally
      call.close()
      con.setAutoCommit(true)
  }

  connFixture.test("testGetResultSetWithoutArgUnsupportedConversion") { con =>
    val call = con.prepareCall(func + pkgName + "getResultSetWithoutArg () }")
    try
      con.setAutoCommit(false) // ref cursors only work if auto commit is off
      call.registerOutParameter(1, Types.REF_CURSOR)
      call.execute()
      intercept[SQLException] {
        // this should never be allowed even if more types will be implemented in the future
        call.getObject(1, classOf[ResultSetMetaData])
      }
    finally
      call.close()
      con.setAutoCommit(true)
  }

  connFixture.test("testRegisterOutParameter") { con =>
    val cs = con.prepareCall("{ ? = call xxxx.yyyy (?,?,?,?)}")
    cs.registerOutParameter(1, Types.REF_CURSOR)
    cs.setLong(2, 1000L)
    cs.setLong(3, 500)
    cs.setLong(4, 3000)
    cs.setNull(5, Types.NUMERIC)
  }

  connFixture.test("testRegisterInoutParameter") { con =>
    val cs = con.prepareCall("{call xxxx.yyyy (?)}")
    cs.setNull(1, Types.REF_CURSOR)
    cs.registerOutParameter(1, Types.REF_CURSOR)
  }
