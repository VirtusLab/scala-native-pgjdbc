/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, PreparedStatement, ResultSet, Statement}

import org.postgresql.core.ServerVersion

/** Ported from pgjdbc's JsonbTest.java. */
class JsonbTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private def jsonbFixture(binaryMode: BinaryMode) = FunFixture[Connection](
    setup = _ =>
      val con = TestUtil.openDB(binaryMode.connProps)
      assume(
        TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_4),
        "jsonb tests require PostgreSQL 9.4+"
      )
      TestUtil.createTable(con, "jsonbtest", "detail jsonb")
      val stmt = con.createStatement()
      stmt.executeUpdate("INSERT INTO jsonbtest (detail) VALUES ('{\"a\": 1}')")
      stmt.executeUpdate("INSERT INTO jsonbtest (detail) VALUES ('{\"b\": 1}')")
      stmt.executeUpdate("INSERT INTO jsonbtest (detail) VALUES ('{\"c\": 1}')")
      stmt.close()
      con
    ,
    teardown = con =>
      TestUtil.dropTable(con, "jsonbtest")
      con.close()
  )

  for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force) do
    val fixture = jsonbFixture(binaryMode)

    fixture.test(s"testJsonbNonPreparedStatement ($binaryMode)") { con =>
      val stmt = con.createStatement()
      val rs = stmt.executeQuery("SELECT count(1) FROM jsonbtest WHERE detail ? 'a' = false;")
      assert(rs.next())
      assertEquals(rs.getInt(1), 2)
      rs.close()
      stmt.close()
    }

    fixture.test(s"testJsonbPreparedStatement ($binaryMode)") { con =>
      val stmt = con.prepareStatement("SELECT count(1) FROM jsonbtest WHERE detail ?? 'a' = false;")
      val rs = stmt.executeQuery()
      assert(rs.next())
      assertEquals(rs.getInt(1), 2)
      rs.close()
      stmt.close()
    }

    fixture.test(s"jsonbArray ($binaryMode)") { con =>
      jsonArrayGet(con, "jsonb", classOf[String])
    }

    fixture.test(s"jsonArray ($binaryMode)") { con =>
      jsonArrayGet(con, "json", classOf[String])
    }

  private def jsonArrayGet(con: Connection, typeName: String, arrayElement: Class[?]): Unit =
    val stmt = con.prepareStatement(s"SELECT '{[2],[3]}'::$typeName[]")
    val rs = stmt.executeQuery()
    assert(rs.next())
    val array = rs.getArray(1)
    val objectArray = array.getArray().asInstanceOf[Array[Object]]
    assertEquals(java.util.Arrays.deepToString(objectArray), "[[2], [3]]")
    assertEquals(
      objectArray(0).getClass.getName + ", " + objectArray(1).getClass.getName,
      arrayElement.getName + ", " + arrayElement.getName
    )
    rs.close()
    stmt.close()

end JsonbTests
