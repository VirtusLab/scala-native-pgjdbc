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

/** Ported from pgjdbc's jdbc2/RefCursorTest.java.
 *
 * RefCursor ResultSet tests. For backwards compatibility reasons we verify
 * that ref cursors can be registered with both Types.OTHER and Types.REF_CURSOR.
 */
class RefCursorTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  // Parameterize over cursor type, mirroring the Java @ParameterizedClass
  private val cursorTypes: List[(String, Int)] = List(
    "OTHER" -> Types.OTHER,
    "REF_CURSOR" -> Types.REF_CURSOR
  )

  override def beforeAll(): Unit =
    val con = TestUtil.openDB()
    try
      TestUtil.assumeCallableStatementsSupported(con)
    finally
      TestUtil.closeDB(con)

  for (typeName, cursorType) <- cursorTypes do

    val fixture = FunFixture[Connection](
      setup = _ =>
        val c = TestUtil.openDB()
        val stmt = c.createStatement()

        TestUtil.createTable(c, "testrs", "id integer primary key")

        stmt.executeUpdate("INSERT INTO testrs VALUES (1)")
        stmt.executeUpdate("INSERT INTO testrs VALUES (2)")
        stmt.executeUpdate("INSERT INTO testrs VALUES (3)")
        stmt.executeUpdate("INSERT INTO testrs VALUES (4)")
        stmt.executeUpdate("INSERT INTO testrs VALUES (6)")
        stmt.executeUpdate("INSERT INTO testrs VALUES (9)")

        // Create the functions.
        stmt.execute(
          "CREATE OR REPLACE FUNCTION testspg__getRefcursor () RETURNS refcursor AS '"
            + "declare v_resset refcursor; begin open v_resset for select id from testrs order by id; "
            + "return v_resset; end;' LANGUAGE plpgsql;"
        )
        stmt.execute(
          "CREATE OR REPLACE FUNCTION testspg__getEmptyRefcursor () RETURNS refcursor AS '"
            + "declare v_resset refcursor; begin open v_resset for select id from testrs where id < 1 order by id; "
            + "return v_resset; end;' LANGUAGE plpgsql;"
        )
        stmt.close()
        c.setAutoCommit(false)
        c
      ,
      teardown = c =>
        c.setAutoCommit(true)
        val stmt = c.createStatement()
        stmt.execute("DROP FUNCTION IF EXISTS testspg__getRefcursor();")
        stmt.execute("DROP FUNCTION IF EXISTS testspg__getEmptyRefcursor();")
        stmt.close()
        TestUtil.dropTable(c, "testrs")
        TestUtil.closeDB(c)
    )

    // --- testResult ---
    fixture.test(s"testResult - ref cursor returns correct rows ($typeName)") { con =>
      val call = con.prepareCall("{ ? = call testspg__getRefcursor () }")
      call.registerOutParameter(1, cursorType)
      call.execute()
      val rs = call.getObject(1).asInstanceOf[ResultSet]

      assert(rs.next())
      assertEquals(rs.getInt(1), 1)

      assert(rs.next())
      assertEquals(rs.getInt(1), 2)

      assert(rs.next())
      assertEquals(rs.getInt(1), 3)

      assert(rs.next())
      assertEquals(rs.getInt(1), 4)

      assert(rs.next())
      assertEquals(rs.getInt(1), 6)

      assert(rs.next())
      assertEquals(rs.getInt(1), 9)

      assert(!rs.next())
      rs.close()

      call.close()
    }

    // --- testEmptyResult ---
    fixture.test(s"testEmptyResult - ref cursor with no rows ($typeName)") { con =>
      val call = con.prepareCall("{ ? = call testspg__getEmptyRefcursor () }")
      call.registerOutParameter(1, cursorType)
      call.execute()

      val rs = call.getObject(1).asInstanceOf[ResultSet]
      assert(!rs.next())
      rs.close()

      call.close()
    }

    // --- testMetaData ---
    fixture.test(s"testMetaData - ref cursor result set metadata ($typeName)") { con =>
      val call = con.prepareCall("{ ? = call testspg__getRefcursor () }")
      call.registerOutParameter(1, cursorType)
      call.execute()

      val rs = call.getObject(1).asInstanceOf[ResultSet]
      val rsmd = rs.getMetaData()
      assert(rsmd != null)
      assertEquals(rsmd.getColumnCount(), 1)
      assertEquals(rsmd.getColumnType(1), Types.INTEGER)
      assertEquals(rsmd.getColumnTypeName(1), "int4")
      rs.close()

      call.close()
    }

    // --- testResultType ---
    fixture.test(s"testResultType - ref cursor with scroll insensitive ($typeName)") { con =>
      val call = con.prepareCall(
        "{ ? = call testspg__getRefcursor () }",
        ResultSet.TYPE_SCROLL_INSENSITIVE,
        ResultSet.CONCUR_READ_ONLY
      )
      call.registerOutParameter(1, cursorType)
      call.execute()
      val rs = call.getObject(1).asInstanceOf[ResultSet]

      assertEquals(rs.getType(), ResultSet.TYPE_SCROLL_INSENSITIVE)
      assertEquals(rs.getConcurrency(), ResultSet.CONCUR_READ_ONLY)

      assert(rs.last())
      assertEquals(rs.getRow(), 6)
      rs.close()
      call.close()
    }
