/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, PreparedStatement, ResultSet, SQLException, Statement, Types}

import org.postgresql.PGStatement
import org.postgresql.jdbc.PreferQueryMode

/** Ported from pgjdbc's ServerPreparedStmtTest.java. */
class ServerPreparedStmtTests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private def setUseServerPrepare(pstmt: PreparedStatement, flag: Boolean): Unit =
    pstmt.unwrap(classOf[PGStatement]).setUseServerPrepare(flag)

  private val spsFixture = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      TestUtil.assumeNotSimpleQueryMode(
        c,
        "Server-prepared statements are not supported in simple protocol, thus ignoring the tests"
      )
      TestUtil.createTempTable(c, "testsps", "id integer, value boolean")
      val stmt = c.createStatement()
      stmt.executeUpdate("INSERT INTO testsps VALUES (1,'t')")
      stmt.executeUpdate("INSERT INTO testsps VALUES (2,'t')")
      stmt.executeUpdate("INSERT INTO testsps VALUES (3,'t')")
      stmt.executeUpdate("INSERT INTO testsps VALUES (4,'t')")
      stmt.executeUpdate("INSERT INTO testsps VALUES (6,'t')")
      stmt.executeUpdate("INSERT INTO testsps VALUES (9,'f')")
      stmt.close()
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "testsps")
      TestUtil.closeDB(c)
  )

  // --- testEmptyResults ---
  spsFixture.test("emptyResults - server-prepared query returning no rows") { con =>
    val pstmt = con.prepareStatement("SELECT * FROM testsps WHERE id = ?")
    setUseServerPrepare(pstmt, true)
    for i <- 0 until 10 do
      pstmt.setInt(1, -1)
      val rs = pstmt.executeQuery()
      assert(!rs.next())
      rs.close()
    pstmt.close()
  }

  // --- testPreparedExecuteCount ---
  spsFixture.test("preparedExecuteCount - server-prepared update returns correct count") { con =>
    val pstmt = con.prepareStatement("UPDATE testsps SET id = id + 44")
    setUseServerPrepare(pstmt, true)
    val count = pstmt.executeUpdate()
    assertEquals(count, 6)
    pstmt.close()
  }

  // --- testPreparedStatementsNoBinds ---
  spsFixture.test("preparedStatementsNoBinds - server-prepared statement with no parameters") { con =>
    val pstmt = con.prepareStatement("SELECT * FROM testsps WHERE id = 2")
    setUseServerPrepare(pstmt, true)
    assert(pstmt.unwrap(classOf[PGStatement]).isUseServerPrepare())

    // Test that basic functionality works
    var rs = pstmt.executeQuery()
    assert(rs.next())
    assertEquals(rs.getInt(1), 2)
    rs.close()

    // Verify that subsequent calls still work
    rs = pstmt.executeQuery()
    assert(rs.next())
    assertEquals(rs.getInt(1), 2)
    rs.close()

    // Verify that using the statement still works after turning off prepares
    if !java.lang.Boolean.getBoolean("org.postgresql.forceBinary") then
      setUseServerPrepare(pstmt, false)
      assert(!pstmt.unwrap(classOf[PGStatement]).isUseServerPrepare())

      rs = pstmt.executeQuery()
      assert(rs.next())
      assertEquals(rs.getInt(1), 2)
      rs.close()

    pstmt.close()
  }

  // --- testPreparedStatementsWithOneBind ---
  spsFixture.test("preparedStatementsWithOneBind - server-prepared statement with one parameter") { con =>
    val pstmt = con.prepareStatement("SELECT * FROM testsps WHERE id = ?")
    setUseServerPrepare(pstmt, true)
    assert(pstmt.unwrap(classOf[PGStatement]).isUseServerPrepare())

    // Test that basic functionality works
    pstmt.setInt(1, 2)
    var rs = pstmt.executeQuery()
    assert(rs.next())
    assertEquals(rs.getInt(1), 2)
    rs.close()

    // Verify that subsequent calls still work
    rs = pstmt.executeQuery()
    assert(rs.next())
    assertEquals(rs.getInt(1), 2)
    rs.close()

    // Verify that using the statement still works after turning off prepares
    if !java.lang.Boolean.getBoolean("org.postgresql.forceBinary") then
      setUseServerPrepare(pstmt, false)
      assert(!pstmt.unwrap(classOf[PGStatement]).isUseServerPrepare())

      pstmt.setInt(1, 9)
      rs = pstmt.executeQuery()
      assert(rs.next())
      assertEquals(rs.getInt(1), 9)
      rs.close()

    pstmt.close()
  }

  // --- testBooleanObjectBind ---
  spsFixture.test("booleanObjectBind - bind boolean-as-object with BIT type") { con =>
    val pstmt = con.prepareStatement("SELECT * FROM testsps WHERE value = ?")
    setUseServerPrepare(pstmt, true)
    assert(pstmt.unwrap(classOf[PGStatement]).isUseServerPrepare())

    pstmt.setObject(1, java.lang.Boolean.FALSE, Types.BIT)
    val rs = pstmt.executeQuery()
    assert(rs.next())
    assertEquals(rs.getInt(1), 9)
    rs.close()
  }

  // --- testBooleanIntegerBind ---
  spsFixture.test("booleanIntegerBind - bind boolean-as-integer") { con =>
    val pstmt = con.prepareStatement("SELECT * FROM testsps WHERE id = ?")
    setUseServerPrepare(pstmt, true)
    assert(pstmt.unwrap(classOf[PGStatement]).isUseServerPrepare())

    pstmt.setObject(1, java.lang.Boolean.TRUE, Types.INTEGER)
    val rs = pstmt.executeQuery()
    assert(rs.next())
    assertEquals(rs.getInt(1), 1)
    rs.close()
  }

  // --- testBooleanBind ---
  spsFixture.test("booleanBind - bind native boolean type") { con =>
    val pstmt = con.prepareStatement("SELECT * FROM testsps WHERE value = ?")
    setUseServerPrepare(pstmt, true)
    assert(pstmt.unwrap(classOf[PGStatement]).isUseServerPrepare())

    pstmt.setBoolean(1, false)
    val rs = pstmt.executeQuery()
    assert(rs.next())
    assertEquals(rs.getInt(1), 9)
    rs.close()
  }

  // --- testPreparedStatementsWithBinds ---
  spsFixture.test("preparedStatementsWithBinds - server-prepared statement with multiple parameters") { con =>
    val pstmt = con.prepareStatement("SELECT * FROM testsps WHERE id = ? or id = ?")
    setUseServerPrepare(pstmt, true)
    assert(pstmt.unwrap(classOf[PGStatement]).isUseServerPrepare())

    // Test that basic functionality works - bind different datatypes
    pstmt.setInt(1, 2)
    pstmt.setLong(2, 2L)
    var rs = pstmt.executeQuery()
    assert(rs.next())
    assertEquals(rs.getInt(1), 2)
    rs.close()

    // Verify that subsequent calls still work
    rs = pstmt.executeQuery()
    assert(rs.next())
    assertEquals(rs.getInt(1), 2)
    rs.close()

    pstmt.close()
  }

  // --- testSPSToggle ---
  spsFixture.test("spsToggle - toggle UseServerPrepare before query execution") { con =>
    // Verify we can toggle UseServerPrepare safely before a query is executed.
    val pstmt = con.prepareStatement("SELECT * FROM testsps WHERE id = 2")
    setUseServerPrepare(pstmt, true)
    setUseServerPrepare(pstmt, false)
    pstmt.close()
  }

  // --- testBytea ---
  spsFixture.test("bytea - setBytes with server-prepared update") { con =>
    // Verify we can use setBytes() with a server-prepared update.
    try
      TestUtil.createTempTable(con, "testsps_bytea", "data bytea")
      val pstmt = con.prepareStatement("INSERT INTO testsps_bytea(data) VALUES (?)")
      setUseServerPrepare(pstmt, true)
      pstmt.setBytes(1, new Array[Byte](100))
      pstmt.executeUpdate()
      pstmt.close()
    finally
      TestUtil.dropTable(con, "testsps_bytea")
  }

  // --- testCreateTable ---
  spsFixture.test("createTable - CREATE TABLE with server prepare does not error") { con =>
    // CREATE TABLE isn't supported by PREPARE; the driver should realize this and
    // still complete without error.
    val pstmt = con.prepareStatement("CREATE TABLE testsps_bad(data int)")
    setUseServerPrepare(pstmt, true)
    pstmt.executeUpdate()
    pstmt.close()
    TestUtil.dropTable(con, "testsps_bad")
  }

  // --- testMultistatement ---
  spsFixture.test("multistatement - server-prepared multi-statement insert") { con =>
    // Shouldn't try to PREPARE this one, if we do we get:
    // PREPARE x(int,int) AS INSERT .... $1 ; INSERT ... $2 -- syntax error
    try
      TestUtil.createTempTable(con, "testsps_multiple", "data int")
      val pstmt = con.prepareStatement(
        "INSERT INTO testsps_multiple(data) VALUES (?); INSERT INTO testsps_multiple(data) VALUES (?)"
      )
      setUseServerPrepare(pstmt, true)
      pstmt.setInt(1, 1)
      pstmt.setInt(2, 2)
      pstmt.executeUpdate() // Two inserts.

      pstmt.setInt(1, 3)
      pstmt.setInt(2, 4)
      pstmt.executeUpdate() // Two more inserts.

      val check = con.createStatement().executeQuery("SELECT COUNT(*) FROM testsps_multiple")
      assert(check.next())
      assertEquals(check.getInt(1), 4)
      check.close()
      pstmt.close()
    finally
      TestUtil.dropTable(con, "testsps_multiple")
  }

  // --- testTypeChange ---
  spsFixture.test("typeChange - change parameter type between executions") { con =>
    val pstmt = con.prepareStatement("SELECT CAST (? AS TEXT)")
    setUseServerPrepare(pstmt, true)

    // Prepare with int parameter.
    pstmt.setInt(1, 1)
    var rs = pstmt.executeQuery()
    assert(rs.next())
    assertEquals(rs.getInt(1), 1)
    assert(!rs.next())
    rs.close()

    // Change to text parameter, check it still works.
    pstmt.setString(1, "test string")
    rs = pstmt.executeQuery()
    assert(rs.next())
    assertEquals(rs.getString(1), "test string")
    assert(!rs.next())
    rs.close()

    pstmt.close()
  }
