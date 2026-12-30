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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime

/** Ported from pgjdbc's SetObject310InfinityTest.java. */
class SetObject310InfinityTests extends munit.FunSuite:

  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  case class TestCase(
    binaryMode: BinaryMode,
    max: Any,
    min: Any,
    columnName: String,
    typeName: String
  ):
    def name: String = s"$typeName [binaryMode=$binaryMode]"

  private val testCases: List[TestCase] =
    for
      binaryMode <- List(BinaryMode.Regular, BinaryMode.Force)
      tc <- List(
        TestCase(binaryMode, OffsetDateTime.MAX, OffsetDateTime.MIN, "timestamp_without_time_zone_column", "testTimestamptz"),
        TestCase(binaryMode, LocalDateTime.MAX, LocalDateTime.MIN, "timestamp_without_time_zone_column", "testTimestamp"),
        TestCase(binaryMode, LocalDate.MAX, LocalDate.MIN, "date_column", "testDate")
      )
    yield tc

  private def insert(con: Connection, data: Any, columnName: String, sqlType: Option[Int]): Unit =
    val ps = con.prepareStatement(TestUtil.insertSQL("table1", columnName, "?"))
    try
      sqlType match
        case Some(t) => ps.setObject(1, data, t)
        case None    => ps.setObject(1, data)
      assertEquals(ps.executeUpdate(), 1)
    finally
      ps.close()

  private def readString(con: Connection, columnName: String): String =
    val st = con.createStatement()
    try
      val rs = st.executeQuery(TestUtil.selectSQL("table1", columnName))
      try
        assertNotEquals(rs, null)
        assert(rs.next())
        rs.getString(1)
      finally
        rs.close()
    finally
      st.close()

  private def delete(con: Connection): Unit =
    val st = con.createStatement()
    try
      st.execute("DELETE FROM table1")
    finally
      st.close()

  private def runTestForType(con: Connection, max: Any, min: Any, columnName: String): Unit =
    insert(con, max, columnName, None)
    val readbackMax = readString(con, columnName)
    assertEquals(readbackMax, "infinity")
    delete(con)

    insert(con, min, columnName, None)
    val readbackMin = readString(con, columnName)
    assertEquals(readbackMin, "-infinity")
    delete(con)

  for tc <- testCases do
    val fixture = FunFixture[Connection](
      setup = { _ =>
        val con = TestUtil.openDB(tc.binaryMode.connProps)
        assume(
          TestUtil.haveMinimumServerVersion(con, org.postgresql.core.ServerVersion.v8_4),
          "PostgreSQL 8.3 does not support 'infinity' for 'date'"
        )
        TestUtil.createTable(
          con,
          "table1",
          "timestamp_without_time_zone_column timestamp without time zone," +
          "timestamp_with_time_zone_column timestamp with time zone," +
          "date_column date"
        )
        con
      },
      teardown = { con =>
        TestUtil.dropTable(con, "table1")
        TestUtil.closeDB(con)
      }
    )

    fixture.test(tc.name) { con =>
      runTestForType(con, tc.max, tc.min, tc.columnName)
    }
