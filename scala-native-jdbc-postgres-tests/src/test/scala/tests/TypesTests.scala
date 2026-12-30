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

import org.postgresql.PGConnection
import org.postgresql.jdbc.PreferQueryMode

/** Ported from pgjdbc's TypesTest.java. */
class TypesTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  val fixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      val stmt = c.createStatement()
      stmt.execute(
        "CREATE OR REPLACE FUNCTION return_bool(boolean) RETURNS boolean AS 'BEGIN RETURN $1; END;' LANGUAGE plpgsql")
      stmt.close()
      c
    ,
    teardown = c =>
      val stmt = c.createStatement()
      stmt.execute("DROP FUNCTION return_bool(boolean)")
      stmt.close()
      c.close()
  )

  fixture.test("testPreparedBoolean") { conn =>
    val pstmt = conn.prepareStatement("SELECT ?,?,?,?")
    pstmt.setNull(1, Types.BOOLEAN)
    pstmt.setObject(2, null, Types.BOOLEAN)
    pstmt.setBoolean(3, true)
    pstmt.setObject(4, java.lang.Boolean.FALSE)
    val rs = pstmt.executeQuery()
    assert(rs.next())
    assert(!rs.getBoolean(1))
    assert(rs.wasNull())
    assertEquals(rs.getObject(2), null)
    assert(rs.getBoolean(3))
    // Only the V3 protocol return will be strongly typed.
    // The V2 path will return a String because it doesn't know
    // any better.
    if conn.unwrap(classOf[PGConnection]).getPreferQueryMode() != PreferQueryMode.SIMPLE then
      TestUtil.assertObjectEquals(rs.getObject(4), java.lang.Boolean.FALSE)
    rs.close()
    pstmt.close()
  }

  fixture.test("testPreparedByte") { conn =>
    val pstmt = conn.prepareStatement("SELECT ?,?")
    pstmt.setByte(1, 1.toByte)
    pstmt.setObject(2, 2.toByte)
    val rs = pstmt.executeQuery()
    assert(rs.next())
    assertEquals(rs.getByte(1), 1.toByte)
    assert(!rs.wasNull())
    assertEquals(rs.getByte(2), 2.toByte)
    assert(!rs.wasNull())
    rs.close()
    pstmt.close()
  }

  fixture.test("testCallableBoolean") { conn =>
    TestUtil.assumeCallableStatementsSupported(conn)
    val cs = conn.prepareCall("{? = call return_bool(?)}")
    cs.registerOutParameter(1, Types.BOOLEAN)
    cs.setBoolean(2, true)
    cs.execute()
    assert(cs.getBoolean(1))
    cs.close()
  }

  fixture.test("testUnknownType") { conn =>
    val stmt = conn.createStatement()
    val rs = stmt.executeQuery("select 'foo1' as icon1, 'foo2' as icon2 ")
    assert(rs.next())
    assertEquals(rs.getString("icon1"), "foo1", "failed")
    assertEquals(rs.getString("icon2"), "foo2", "failed")
    rs.close()
    stmt.close()
  }

end TypesTests
