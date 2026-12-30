/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.math.BigDecimal
import java.sql.*

/**
 * Ported from pgjdbc's jdbc2/CallableStmtTest.java.
 */
class CallableStmtTests extends munit.FunSuite:

  val pkgName = "testspg__"
  val func = "{ ? = call "

  val callConn: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      TestUtil.assumeCallableStatementsSupported(c)
      TestUtil.createTable(c, "int_table", "id int")
      val stmt = c.createStatement()
      stmt.execute(
        "CREATE OR REPLACE FUNCTION testspg__getString (varchar) "
          + "RETURNS varchar AS ' DECLARE inString alias for $1; begin "
          + "return ''bob''; end; ' LANGUAGE plpgsql;")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION testspg__getDouble (float) "
          + "RETURNS float AS ' DECLARE inString alias for $1; begin "
          + "return 42.42; end; ' LANGUAGE plpgsql;")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION testspg__getVoid (float) "
          + "RETURNS void AS ' DECLARE inString alias for $1; begin "
          + " return; end; ' LANGUAGE plpgsql;")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION testspg__getInt (int) RETURNS int "
          + " AS 'DECLARE inString alias for $1; begin "
          + "return 42; end;' LANGUAGE plpgsql;")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION testspg__getShort (int2) RETURNS int2 "
          + " AS 'DECLARE inString alias for $1; begin "
          + "return 42; end;' LANGUAGE plpgsql;")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION testspg__getNumeric (numeric) "
          + "RETURNS numeric AS ' DECLARE inString alias for $1; "
          + "begin return 42; end; ' LANGUAGE plpgsql;")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION testspg__getNumericWithoutArg() "
          + "RETURNS numeric AS '  "
          + "begin return 42; end; ' LANGUAGE plpgsql;")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION testspg__getarray() RETURNS int[] as "
          + "'SELECT ''{1,2}''::int[];' LANGUAGE sql")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION testspg__raisenotice() RETURNS int as "
          + "'BEGIN RAISE NOTICE ''hello'';  RAISE NOTICE ''goodbye''; RETURN 1; END;' LANGUAGE plpgsql")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION testspg__insertInt(int) RETURNS int as "
          + "'BEGIN INSERT INTO int_table(id) VALUES ($1); RETURN 1; END;' LANGUAGE plpgsql")
      stmt.close()
      c
    ,
    teardown = c =>
      val stmt = c.createStatement()
      TestUtil.dropTable(c, "int_table")
      stmt.execute("drop FUNCTION testspg__getString (varchar);")
      stmt.execute("drop FUNCTION testspg__getDouble (float);")
      stmt.execute("drop FUNCTION testspg__getVoid(float);")
      stmt.execute("drop FUNCTION testspg__getInt (int);")
      stmt.execute("drop FUNCTION testspg__getShort(int2)")
      stmt.execute("drop FUNCTION testspg__getNumeric (numeric);")
      stmt.execute("drop FUNCTION testspg__getNumericWithoutArg ();")
      stmt.execute("DROP FUNCTION testspg__getarray();")
      stmt.execute("DROP FUNCTION testspg__raisenotice();")
      stmt.execute("DROP FUNCTION testspg__insertInt(int);")
      stmt.close()
      c.close()
  )

  // --- testGetUpdateCount ---
  callConn.test("getUpdateCount") { con =>
    var call = con.prepareCall(func + pkgName + "getDouble (?) }")
    call.setDouble(2, 3.04)
    call.registerOutParameter(1, Types.DOUBLE)
    call.execute()
    assertEquals(call.getUpdateCount(), -1)
    assert(call.getResultSet() == null)
    assertEqualsDouble(call.getDouble(1), 42.42, 0.00001)
    call.close()

    // test without an out parameter
    call = con.prepareCall("{ call " + pkgName + "getDouble(?) }")
    call.setDouble(1, 3.04)
    call.execute()
    assertEquals(call.getUpdateCount(), -1)
    val rs = call.getResultSet()
    assert(rs != null)
    assert(rs.next())
    assertEqualsDouble(rs.getDouble(1), 42.42, 0.00001)
    assert(!rs.next())
    rs.close()

    assertEquals(call.getUpdateCount(), -1)
    assert(!call.getMoreResults())
    call.close()
  }

  // --- testGetDouble ---
  callConn.test("getDouble") { con =>
    var call = con.prepareCall(func + pkgName + "getDouble (?) }")
    call.setDouble(2, 3.04)
    call.registerOutParameter(1, Types.DOUBLE)
    call.execute()
    assertEqualsDouble(call.getDouble(1), 42.42, 0.00001)

    // test without an out parameter
    call = con.prepareCall("{ call " + pkgName + "getDouble(?) }")
    call.setDouble(1, 3.04)
    call.execute()

    call = con.prepareCall("{ call " + pkgName + "getVoid(?) }")
    call.setDouble(1, 3.04)
    call.execute()
  }

  // --- testGetInt ---
  callConn.test("getInt") { con =>
    val call = con.prepareCall(func + pkgName + "getInt (?) }")
    call.setInt(2, 4)
    call.registerOutParameter(1, Types.INTEGER)
    call.execute()
    assertEquals(call.getInt(1), 42)
  }

  // --- testGetShort ---
  callConn.test("getShort") { con =>
    val call = con.prepareCall(func + pkgName + "getShort (?) }")
    call.setShort(2, 4.toShort)
    call.registerOutParameter(1, Types.SMALLINT)
    call.execute()
    assertEquals(call.getShort(1).toInt, 42)
  }

  // --- testGetNumeric ---
  callConn.test("getNumeric") { con =>
    val call = con.prepareCall(func + pkgName + "getNumeric (?) }")
    call.setBigDecimal(2, new BigDecimal(4))
    call.registerOutParameter(1, Types.NUMERIC)
    call.execute()
    assertEquals(call.getBigDecimal(1), new BigDecimal(42))
  }

  // --- testGetNumericWithoutArg ---
  callConn.test("getNumericWithoutArg") { con =>
    val call = con.prepareCall(func + pkgName + "getNumericWithoutArg () }")
    call.registerOutParameter(1, Types.NUMERIC)
    call.execute()
    assertEquals(call.getBigDecimal(1), new BigDecimal(42))
  }

  // --- testGetString ---
  callConn.test("getString") { con =>
    val call = con.prepareCall(func + pkgName + "getString (?) }")
    call.setString(2, "foo")
    call.registerOutParameter(1, Types.VARCHAR)
    call.execute()
    assertEquals(call.getString(1), "bob")
  }

  // --- testGetArray ---
  callConn.test("getArray") { con =>
    val call = con.prepareCall(func + pkgName + "getarray()}")
    call.registerOutParameter(1, Types.ARRAY)
    call.execute()
    val arr = call.getArray(1)
    val rs = arr.getResultSet()
    assert(rs.next())
    assertEquals(rs.getInt(1), 1)
    assert(rs.next())
    assertEquals(rs.getInt(1), 2)
    assert(!rs.next())
  }

  // --- testRaiseNotice ---
  callConn.test("raiseNotice") { con =>
    val statement = con.createStatement()
    statement.execute("SET SESSION client_min_messages = 'NOTICE'")
    val call = con.prepareCall(func + pkgName + "raisenotice()}")
    call.registerOutParameter(1, Types.INTEGER)
    call.execute()
    val warn = call.getWarnings()
    assert(warn != null)
    assertEquals(warn.getMessage(), "hello")
    val warn2 = warn.getNextWarning()
    assert(warn2 != null)
    assertEquals(warn2.getMessage(), "goodbye")
    assertEquals(call.getInt(1), 1)
  }

  // --- testWasNullBeforeFetch ---
  callConn.test("wasNullBeforeFetch") { con =>
    val cs = con.prepareCall("{? = call lower(?)}")
    cs.registerOutParameter(1, Types.VARCHAR)
    cs.setString(2, "Hi")
    val e = intercept[SQLException] {
      cs.wasNull()
    }
    assert(e.isInstanceOf[SQLException])
  }

  // --- testFetchBeforeExecute ---
  callConn.test("fetchBeforeExecute") { con =>
    val cs = con.prepareCall("{? = call lower(?)}")
    cs.registerOutParameter(1, Types.VARCHAR)
    cs.setString(2, "Hi")
    val e = intercept[SQLException] {
      cs.getString(1)
    }
    assert(e.isInstanceOf[SQLException])
  }

  // --- testFetchWithNoResults ---
  callConn.test("fetchWithNoResults") { con =>
    val cs = con.prepareCall("{call now()}")
    cs.execute()
    val e = intercept[SQLException] {
      cs.getObject(1)
    }
    assert(e.isInstanceOf[SQLException])
  }

  // --- testBadStmt ---
  callConn.test("badStmt") { con =>
    tryOneBadStmt(con, "{ ?= " + pkgName + "getString (?) }")
    tryOneBadStmt(con, "{ ?= call getString (?) ")
    tryOneBadStmt(con, "{ = ? call getString (?); }")
  }

  // --- testBatchCall ---
  callConn.test("batchCall") { con =>
    val call = con.prepareCall("{ call " + pkgName + "insertInt(?) }")
    call.setInt(1, 1)
    call.addBatch()
    call.setInt(1, 2)
    call.addBatch()
    call.setInt(1, 3)
    call.addBatch()
    call.executeBatch()
    call.close()

    val stmt = con.createStatement()
    val rs = stmt.executeQuery("SELECT id FROM int_table ORDER BY id")
    assert(rs.next())
    assertEquals(rs.getInt(1), 1)
    assert(rs.next())
    assertEquals(rs.getInt(1), 2)
    assert(rs.next())
    assertEquals(rs.getInt(1), 3)
    assert(!rs.next())
  }

  // --- helpers ---

  private def tryOneBadStmt(con: Connection, sql: String): Unit =
    intercept[SQLException] {
      con.prepareCall(sql)
    }

end CallableStmtTests
