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
import java.text.SimpleDateFormat
import java.util.{Calendar, TimeZone}

import org.postgresql.util.{PGInterval, PGTimestamp}

/** Ported from pgjdbc's jdbc2/PGTimestampTest.java. */
class PGTimestampTests extends BaseTest:

  private val TEST_TABLE = "testtimestamp"

  val tsConn: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      TestUtil.createTable(c, TEST_TABLE, "ts timestamp, tz timestamp with time zone")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, TEST_TABLE)
      TestUtil.closeDB(c)
  )

  private def createSimpleDateFormat(timestamp: PGTimestamp): SimpleDateFormat =
    var pattern = "yyyy-MM-dd HH:mm:ss.SSS"
    if timestamp.getCalendar() != null then
      pattern += " Z"
    val sdf = new SimpleDateFormat(pattern)
    if timestamp.getCalendar() != null then
      sdf.setTimeZone(timestamp.getCalendar().getTimeZone)
    sdf

  private def verifyTimestampWithInterval(
      con: Connection,
      timestamp: PGTimestamp,
      interval: PGInterval,
      useSetObject: Boolean
  ): Unit =
    // Construct the SQL query.
    val sql =
      if timestamp.getCalendar() != null then "SELECT ?::timestamp with time zone + ?"
      else "SELECT ?::timestamp + ?"

    // Execute a query using a casted timestamp string + PGInterval.
    var ps = con.prepareStatement(sql)
    val sdf = createSimpleDateFormat(timestamp)
    val timestampString = sdf.format(timestamp)
    ps.setString(1, timestampString)
    ps.setObject(2, interval)
    var rs = ps.executeQuery()
    assert(rs != null)

    assert(rs.next())
    val result1 = rs.getTimestamp(1)
    assert(result1 != null)
    ps.close()

    // Execute a query as PGTimestamp + PGInterval.
    ps = con.prepareStatement("SELECT ? + ?")
    if useSetObject then
      ps.setObject(1, timestamp)
    else
      ps.setTimestamp(1, timestamp)
    ps.setObject(2, interval)
    rs = ps.executeQuery()

    // Verify that the query produces the same results.
    assert(rs.next())
    val result2 = rs.getTimestamp(1)
    assertEquals(result1, result2)
    ps.close()

  private def verifyInsertAndSelect(
      con: Connection,
      timestamp: PGTimestamp,
      useSetObject: Boolean
  ): Unit =
    // Construct the INSERT statement of a casted timestamp string.
    val sql =
      if timestamp.getCalendar() != null then
        s"INSERT INTO $TEST_TABLE VALUES (?::timestamp with time zone, ?::timestamp with time zone)"
      else
        s"INSERT INTO $TEST_TABLE VALUES (?::timestamp, ?::timestamp)"

    val sdf = createSimpleDateFormat(timestamp)

    // Insert the timestamps as casted strings.
    val pstmt1 = con.prepareStatement(sql)
    pstmt1.setString(1, sdf.format(timestamp))
    pstmt1.setString(2, sdf.format(timestamp))
    assertEquals(pstmt1.executeUpdate(), 1)

    // Insert the timestamps as PGTimestamp objects.
    val pstmt2 = con.prepareStatement(s"INSERT INTO $TEST_TABLE VALUES (?, ?)")

    if useSetObject then
      pstmt2.setObject(1, timestamp)
      pstmt2.setObject(2, timestamp)
    else
      pstmt2.setTimestamp(1, timestamp)
      pstmt2.setTimestamp(2, timestamp)

    assertEquals(pstmt2.executeUpdate(), 1)

    // Query the values back out.
    val stmt = con.createStatement()

    val rs = stmt.executeQuery(TestUtil.selectSQL(TEST_TABLE, "ts,tz"))
    assert(rs != null)

    // Read the casted string values.
    assert(rs.next())

    val ts1 = rs.getTimestamp(1)
    val tz1 = rs.getTimestamp(2)

    // Read the PGTimestamp values.
    assert(rs.next())

    val ts2 = rs.getTimestamp(1)
    val tz2 = rs.getTimestamp(2)

    // Verify that the first and second versions match.
    assertEquals(ts1, ts2)
    assertEquals(tz1, tz2)

    // Clean up.
    assertEquals(stmt.executeUpdate(s"DELETE FROM $TEST_TABLE"), 2)
    stmt.close()
    pstmt2.close()
    pstmt1.close()

  // --- timestampWithInterval ---
  tsConn.test("timestampWithInterval - PGTimestamp with PGInterval") { con =>
    assume(TestUtil.haveIntegerDateTimes(con), "Test requires integer date/times")

    var timestamp = new PGTimestamp(System.currentTimeMillis())
    var interval = new PGInterval(0, 0, 0, 1, 2, 3.14)
    verifyTimestampWithInterval(con, timestamp, interval, useSetObject = true)
    verifyTimestampWithInterval(con, timestamp, interval, useSetObject = false)

    timestamp = new PGTimestamp(
      System.currentTimeMillis(),
      Calendar.getInstance(TimeZone.getTimeZone("GMT"))
    )
    interval = new PGInterval(0, 0, 0, 1, 2, 3.14)
    verifyTimestampWithInterval(con, timestamp, interval, useSetObject = true)
    verifyTimestampWithInterval(con, timestamp, interval, useSetObject = false)

    timestamp = new PGTimestamp(
      System.currentTimeMillis(),
      Calendar.getInstance(TimeZone.getTimeZone("GMT+01:00"))
    )
    interval = new PGInterval(-3, -2, -1, 1, 2, 3.14)
    verifyTimestampWithInterval(con, timestamp, interval, useSetObject = true)
    verifyTimestampWithInterval(con, timestamp, interval, useSetObject = false)
  }

  // --- timeInsertAndSelect ---
  tsConn.test("timeInsertAndSelect - insert and select PGTimestamp objects") { con =>
    val now = System.currentTimeMillis()

    verifyInsertAndSelect(con, new PGTimestamp(now), useSetObject = true)
    verifyInsertAndSelect(con, new PGTimestamp(now), useSetObject = false)

    verifyInsertAndSelect(
      con,
      new PGTimestamp(now, Calendar.getInstance(TimeZone.getTimeZone("GMT"))),
      useSetObject = true
    )
    verifyInsertAndSelect(
      con,
      new PGTimestamp(now, Calendar.getInstance(TimeZone.getTimeZone("GMT"))),
      useSetObject = false
    )

    verifyInsertAndSelect(
      con,
      new PGTimestamp(now, Calendar.getInstance(TimeZone.getTimeZone("GMT+01:00"))),
      useSetObject = true
    )
    verifyInsertAndSelect(
      con,
      new PGTimestamp(now, Calendar.getInstance(TimeZone.getTimeZone("GMT+01:00"))),
      useSetObject = false
    )
  }
