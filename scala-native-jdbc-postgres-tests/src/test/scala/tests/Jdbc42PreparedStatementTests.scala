/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.Connection
import java.sql.Types
import java.time.LocalTime
import java.util.Properties
import org.postgresql.PGProperty
import scala.util.Using

/** Ported from pgjdbc's test/jdbc42/PreparedStatementTest.java. */
class Jdbc42PreparedStatementTests extends munit.FunSuite {
  private var con: Connection = null

  override def beforeEach(context: BeforeEach): Unit = {
    val props = new Properties()
    PGProperty.PREFER_QUERY_MODE.set(props, "simple")
    con = TestUtil.openDB(props)
    TestUtil.createTable(con, "timestamptztable", "tstz timestamptz")
    TestUtil.createTable(con, "timetztable", "ttz timetz")
    TestUtil.createTable(con, "timetable", "id serial, tt time")
  }

  override def afterEach(context: AfterEach): Unit = {
    TestUtil.dropTable(con, "timestamptztable")
    TestUtil.dropTable(con, "timetztable")
    TestUtil.dropTable(con, "timetable")
    TestUtil.closeDB(con)
  }

  test("testSetNumber") {
    val pstmt = con.prepareStatement("SELECT ? * 2")

    pstmt.setBigDecimal(1, new java.math.BigDecimal("1.6"))
    val rs = pstmt.executeQuery()
    rs.next()
    val d = rs.getBigDecimal(1)
    pstmt.close()

    assertEquals(d, new java.math.BigDecimal("3.2"))
  }

  test("testSetBoolean") {
    Using.resource(con.prepareStatement("select false union select (select ?)")) { ps =>
      ps.setBoolean(1, true)

      Using.resource(ps.executeQuery()) { rs =>
        assert (rs.next())
        rs.getBoolean(1)
      }
    }
  }

  test("testTimestampTzSetNull") {
    val pstmt = con.prepareStatement("INSERT INTO timestamptztable (tstz) VALUES (?)")

    // valid: fully qualified type to setNull()
    pstmt.setNull(1, Types.TIMESTAMP_WITH_TIMEZONE)
    pstmt.executeUpdate()

    // valid: fully qualified type to setObject()
    pstmt.setObject(1, null, Types.TIMESTAMP_WITH_TIMEZONE)
    pstmt.executeUpdate()

    pstmt.close()
  }

  test("testTimeTzSetNull") {
    val pstmt = con.prepareStatement("INSERT INTO timetztable (ttz) VALUES (?)")

    // valid: fully qualified type to setNull()
    pstmt.setNull(1, Types.TIME_WITH_TIMEZONE)
    pstmt.executeUpdate()

    // valid: fully qualified type to setObject()
    pstmt.setObject(1, null, Types.TIME_WITH_TIMEZONE)
    pstmt.executeUpdate()

    pstmt.close()
  }

  test("testLocalTimeMax") {
    val pstmt = con.prepareStatement("INSERT INTO timetable (tt) VALUES (?)")

    pstmt.setObject(1, LocalTime.MAX)
    pstmt.executeUpdate()

    pstmt.setObject(1, LocalTime.MIN)
    pstmt.executeUpdate()

    val rs = con.createStatement().executeQuery("select tt from timetable order by id asc")
    assert(rs.next())
    var localTime: LocalTime = rs.getObject(1, classOf[LocalTime])
    assertEquals(localTime, LocalTime.MAX)

    assert(rs.next())
    localTime = rs.getObject(1, classOf[LocalTime])
    assertEquals(localTime, LocalTime.MIN)
  }
}
