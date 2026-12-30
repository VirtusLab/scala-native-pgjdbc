/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, SQLException, Types}
import java.util.{Collections, HashMap, Map}

import org.postgresql.PGConnection
import org.postgresql.core.ServerVersion
import org.postgresql.jdbc.PreferQueryMode

// SELECT 'hstore'::regtype::oid
// SELECT 'hstore[]'::regtype::oid

/** Ported from pgjdbc's org.postgresql.test.extensions.HStoreTest.java (a BaseTest4 without
  * parameters, so the default binary mode only).
  *
  * Needs the hstore extension installed in the test database (`CREATE EXTENSION hstore`, as pgjdbc's
  * docker/postgres-server post-startup.sh does); without it every test is assumed away, as in pgjdbc.
  */
class HStoreTests extends munit.FunSuite:
  // pgjdbc: no timeout. 30s is munit's default, stated explicitly so a hung query fails the test.
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  val conFixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val con = TestUtil.openDB()
      try
        // pgjdbc: BaseTest4's preferQueryMode field, which BaseTest4.setUp reads the same way.
        val preferQueryMode = con.unwrap(classOf[PGConnection]).getPreferQueryMode()
        assume(isHStoreEnabled(con), "server has installed hstore")
        assume(preferQueryMode != PreferQueryMode.SIMPLE, "hstore is not supported in simple protocol only mode")
        assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_3), "hstore requires PostgreSQL 8.3+")
      catch
        case t: Throwable =>
          TestUtil.closeDB(con)
          throw t
      con
    ,
    teardown = con => TestUtil.closeDB(con)
  )

  private def isHStoreEnabled(conn: Connection): Boolean =
    try
      val stmt = conn.createStatement()
      val rs = stmt.executeQuery("SELECT 'a=>1'::hstore::text")
      rs.close()
      stmt.close()
      true
    catch
      case _: SQLException => false

  conFixture.test("testHStoreSelect") { con =>
    val pstmt = con.prepareStatement("SELECT 'a=>1,b=>2'::hstore")
    val rs = pstmt.executeQuery()
    assertEquals(rs.getMetaData().getColumnClassName(1), classOf[Map[?, ?]].getName)
    assert(rs.next())
    val str = rs.getString(1)
    if !("\"a\"=>\"1\", \"b\"=>\"2\"" == str || "\"b\"=>\"2\", \"a\"=>\"1\"" == str) then
      fail("Expected " + "\"a\"=>\"1\", \"b\"=>\"2\"" + " but got " + str)
    val correct = new HashMap[String, String]()
    correct.put("a", "1")
    correct.put("b", "2")
    TestUtil.assertObjectEquals(rs.getObject(1), correct: Object)
  }

  conFixture.test("testHStoreSelectNullValue") { con =>
    val pstmt = con.prepareStatement("SELECT 'a=>NULL'::hstore")
    val rs = pstmt.executeQuery()
    assertEquals(rs.getMetaData().getColumnClassName(1), classOf[Map[?, ?]].getName)
    assert(rs.next())
    assertEquals(rs.getString(1), "\"a\"=>NULL")
    val correct: Map[String, Object] = Collections.singletonMap("a", null)
    TestUtil.assertObjectEquals(rs.getObject(1), correct: Object)
  }

  conFixture.test("testHStoreSend") { con =>
    val correct: Map[String, Integer] = Collections.singletonMap("a", Integer.valueOf(1))
    val pstmt = con.prepareStatement("SELECT ?::text")
    pstmt.setObject(1, correct)
    val rs = pstmt.executeQuery()
    assertEquals(rs.getMetaData().getColumnClassName(1), classOf[String].getName)
    assert(rs.next())
    assertEquals(rs.getString(1), "\"a\"=>\"1\"")
  }

  conFixture.test("testHStoreUsingPSSetObject4") { con =>
    val correct: Map[String, Integer] = Collections.singletonMap("a", Integer.valueOf(1))
    val pstmt = con.prepareStatement("SELECT ?::text")
    pstmt.setObject(1, correct, Types.OTHER, -1)
    val rs = pstmt.executeQuery()
    assertEquals(rs.getMetaData().getColumnClassName(1), classOf[String].getName)
    assert(rs.next())
    assertEquals(rs.getString(1), "\"a\"=>\"1\"")
  }

  conFixture.test("testHStoreSendEscaped") { con =>
    val correct: Map[String, String] = Collections.singletonMap("a", "t'e\ns\"t")
    val pstmt = con.prepareStatement("SELECT ?")
    pstmt.setObject(1, correct)
    val rs = pstmt.executeQuery()
    assertEquals(rs.getMetaData().getColumnClassName(1), classOf[Map[?, ?]].getName)
    assert(rs.next())
    TestUtil.assertObjectEquals(rs.getObject(1), correct: Object)
    assertEquals(rs.getString(1), "\"a\"=>\"t'e\ns\\\"t\"")
  }

end HStoreTests
