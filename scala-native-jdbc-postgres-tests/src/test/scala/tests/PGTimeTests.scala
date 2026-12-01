/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, PreparedStatement, ResultSet, SQLException, Statement, Time}
import java.text.SimpleDateFormat
import java.util.{Calendar, TimeZone}

import org.postgresql.util.{PGInterval, PGTime}

/**
 * Ported from pgjdbc's jdbc2/PGTimeTest.java.
 *
 * Tests PGTime in various scenarios including setTime, setObject for both
 * time with time zone and time without time zone data types.
 */
class PGTimeTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val TEST_TABLE = "testtime"

  val timeConn: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      TestUtil.createTempTable(c, TEST_TABLE, "tm time, tz time with time zone")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, TEST_TABLE)
      TestUtil.closeDB(c)
  )

  private def createSimpleDateFormat(time: PGTime): SimpleDateFormat =
    var pattern = "HH:mm:ss.SSS"
    if time.getCalendar() != null then
      pattern += " Z"
    val sdf = new SimpleDateFormat(pattern)
    if time.getCalendar() != null then
      sdf.setTimeZone(time.getCalendar().getTimeZone)
    sdf

  private def verifyTimeWithInterval(con: Connection, time: PGTime, interval: PGInterval, useSetObject: Boolean): Unit =
    // Construct the SQL query.
    val sql =
      if time.getCalendar() != null then "SELECT ?::time with time zone + ?"
      else "SELECT ?::time + ?"

    val sdf = createSimpleDateFormat(time)

    // Execute a query using a casted time string + PGInterval.
    var stmt = con.prepareStatement(sql)
    stmt.setString(1, sdf.format(time))
    stmt.setObject(2, interval)

    var rs = stmt.executeQuery()
    assert(rs.next())

    val result1 = rs.getTime(1)
    stmt.close()

    // Execute a query using with PGTime + PGInterval.
    stmt = con.prepareStatement("SELECT ? + ?")
    if useSetObject then
      stmt.setObject(1, time)
    else
      stmt.setTime(1, time)
    stmt.setObject(2, interval)

    rs = stmt.executeQuery()
    assert(rs.next())

    val result2 = rs.getTime(1)
    assertEquals(result1, result2)
    stmt.close()

  private def verifyInsertAndSelect(con: Connection, time: PGTime, useSetObject: Boolean): Unit =
    // Construct the INSERT statement of a casted time string.
    val sql =
      if time.getCalendar() != null then
        s"INSERT INTO $TEST_TABLE VALUES (?::time with time zone, ?::time with time zone)"
      else
        s"INSERT INTO $TEST_TABLE VALUES (?::time, ?::time)"

    val sdf = createSimpleDateFormat(time)

    // Insert the times as casted strings.
    val pstmt1 = con.prepareStatement(sql)
    pstmt1.setString(1, sdf.format(time))
    pstmt1.setString(2, sdf.format(time))
    assertEquals(pstmt1.executeUpdate(), 1)

    // Insert the times as PGTime objects.
    val pstmt2 = con.prepareStatement(s"INSERT INTO $TEST_TABLE VALUES (?, ?)")

    if useSetObject then
      pstmt2.setObject(1, time)
      pstmt2.setObject(2, time)
    else
      pstmt2.setTime(1, time)
      pstmt2.setTime(2, time)

    assertEquals(pstmt2.executeUpdate(), 1)

    // Query the values back out.
    val stmt = con.createStatement()

    val rs = stmt.executeQuery(TestUtil.selectSQL(TEST_TABLE, "tm,tz"))
    assert(rs != null)

    // Read the casted string values.
    assert(rs.next())

    val tm1 = rs.getTime(1)
    val tz1 = rs.getTime(2)

    // Read the PGTime values.
    assert(rs.next())

    val tm2 = rs.getTime(1)
    val tz2 = rs.getTime(2)

    // Verify that the first and second versions match.
    assertEquals(tm1, tm2)
    assertEquals(tz1, tz2)

    // Clean up.
    assertEquals(stmt.executeUpdate(s"DELETE FROM $TEST_TABLE"), 2)
    stmt.close()
    pstmt2.close()
    pstmt1.close()

  // --- testTimeWithInterval ---
  timeConn.test("testTimeWithInterval - PGTime + PGInterval produces correct results") { con =>
    assume(TestUtil.haveIntegerDateTimes(con))

    val cal = Calendar.getInstance()
    cal.set(1970, Calendar.JANUARY, 1)

    val now = cal.getTimeInMillis

    verifyTimeWithInterval(con, new PGTime(now), new PGInterval(0, 0, 0, 1, 2, 3.14), true)
    verifyTimeWithInterval(con, new PGTime(now), new PGInterval(0, 0, 0, 1, 2, 3.14), false)

    verifyTimeWithInterval(con, new PGTime(now, Calendar.getInstance(TimeZone.getTimeZone("GMT"))),
      new PGInterval(0, 0, 0, 1, 2, 3.14), true)
    verifyTimeWithInterval(con, new PGTime(now, Calendar.getInstance(TimeZone.getTimeZone("GMT"))),
      new PGInterval(0, 0, 0, 1, 2, 3.14), false)

    verifyTimeWithInterval(con, new PGTime(now, Calendar.getInstance(TimeZone.getTimeZone("GMT+01:00"))),
      new PGInterval(0, 0, 0, 1, 2, 3.456), true)
    verifyTimeWithInterval(con, new PGTime(now, Calendar.getInstance(TimeZone.getTimeZone("GMT+01:00"))),
      new PGInterval(0, 0, 0, 1, 2, 3.456), false)
  }

  // --- testTimeInsertAndSelect ---
  timeConn.test("testTimeInsertAndSelect - insert and select PGTime with time/timetz columns") { con =>
    val cal = Calendar.getInstance()
    cal.set(1970, Calendar.JANUARY, 1)

    val now = cal.getTimeInMillis

    verifyInsertAndSelect(con, new PGTime(now), true)
    verifyInsertAndSelect(con, new PGTime(now), false)

    verifyInsertAndSelect(con, new PGTime(now, Calendar.getInstance(TimeZone.getTimeZone("GMT"))), true)
    verifyInsertAndSelect(con, new PGTime(now, Calendar.getInstance(TimeZone.getTimeZone("GMT"))), false)

    verifyInsertAndSelect(con, new PGTime(now, Calendar.getInstance(TimeZone.getTimeZone("GMT+01:00"))), true)
    verifyInsertAndSelect(con, new PGTime(now, Calendar.getInstance(TimeZone.getTimeZone("GMT+01:00"))), false)
  }
