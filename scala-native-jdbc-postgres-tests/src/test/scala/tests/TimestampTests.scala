/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, Date, PreparedStatement, ResultSet, Statement, Time, Timestamp, Types}
import java.text.SimpleDateFormat
import java.util.{Calendar, GregorianCalendar, TimeZone}
import org.postgresql.PGStatement
import org.postgresql.core.{BaseConnection, ServerVersion}
import org.postgresql.jdbc.TimestampUtils

/**
 * Ported from pgjdbc's TimestampTest.java.
 *
 * Tests get/setTimestamp for both timestamp with time zone and timestamp
 * without time zone datatypes. Parameterized across BinaryMode (Regular/Force).
 */
class TimestampTests extends munit.FunSuite:

  private val TSWTZ_TABLE = "testtimestampwtz"
  private val TSWOTZ_TABLE = "testtimestampwotz"
  private val DATE_TABLE = "testtimestampdate"

  private def getTimestamp(y: Int, m: Int, d: Int, h: Int, mn: Int, se: Int, f: Int, tz: String | Null): Timestamp =
    val ts = s"${TestUtil.fix(y, 4)}-${TestUtil.fix(m, 2)}-${TestUtil.fix(d, 2)} " +
      s"${TestUtil.fix(h, 2)}:${TestUtil.fix(mn, 2)}:${TestUtil.fix(se, 2)} "
    val dateFormat =
      if tz == null then
        new SimpleDateFormat("y-M-d H:m:s")
      else
        new SimpleDateFormat("y-M-d H:m:s z")
    val fullTs = if tz == null then ts else ts + tz
    val date = dateFormat.parse(fullTs)
    val result = new Timestamp(date.getTime)
    result.setNanos(f)
    result

  // Timestamp with timezone constants
  private val TS1WTZ = getTimestamp(1950, 2, 7, 15, 0, 0, 100000000, "GMT-08:00")
  private val TS1WTZ_PGFORMAT = "1950-02-07 15:00:00.1-08"
  private val TS2WTZ = getTimestamp(2000, 2, 7, 15, 0, 0, 120000000, "GMT")
  private val TS2WTZ_PGFORMAT = "2000-02-07 15:00:00.12+00"
  private val TS3WTZ = getTimestamp(2000, 7, 7, 15, 0, 0, 123000000, "GMT")
  private val TS3WTZ_PGFORMAT = "2000-07-07 15:00:00.123+00"
  private val TS4WTZ = getTimestamp(2000, 7, 7, 15, 0, 0, 123456000, "GMT")
  private val TS4WTZ_PGFORMAT = "2000-07-07 15:00:00.123456+00"

  // Timestamp without timezone constants
  private val TS1WOTZ = getTimestamp(1950, 2, 7, 15, 0, 0, 100000000, null)
  private val TS1WOTZ_PGFORMAT = "1950-02-07 15:00:00.1"
  private val TS2WOTZ = getTimestamp(2000, 2, 7, 15, 0, 0, 120000000, null)
  private val TS2WOTZ_PGFORMAT = "2000-02-07 15:00:00.12"
  private val TS3WOTZ = getTimestamp(2000, 7, 7, 15, 0, 0, 123000000, null)
  private val TS3WOTZ_PGFORMAT = "2000-07-07 15:00:00.123"
  private val TS4WOTZ = getTimestamp(2000, 7, 7, 15, 0, 0, 123456000, null)
  private val TS4WOTZ_PGFORMAT = "2000-07-07 15:00:00.123456"
  private val TS5WOTZ = new Timestamp(PGStatement.DATE_NEGATIVE_INFINITY)
  private val TS5WOTZ_PGFORMAT = "-infinity"
  private val TS6WOTZ = new Timestamp(PGStatement.DATE_POSITIVE_INFINITY)
  private val TS6WOTZ_PGFORMAT = "infinity"
  private val TS7WOTZ = getTimestamp(2000, 7, 7, 15, 0, 0, 0, null)
  private val TS7WOTZ_PGFORMAT = "2000-07-07 15:00:00"
  private val TS8WOTZ = getTimestamp(2000, 7, 7, 15, 0, 0, 20400000, null)
  private val TS8WOTZ_PGFORMAT = "2000-07-07 15:00:00.0204"
  private val TS9WOTZ = getTimestamp(2000, 2, 7, 15, 0, 0, 789, null)
  private val TS9WOTZ_PGFORMAT = "2000-02-07 15:00:00.000000789"
  private val TS9WOTZ_ROUNDED = getTimestamp(2000, 2, 7, 15, 0, 0, 1000, null)
  private val TS9WOTZ_ROUNDED_PGFORMAT = "2000-02-07 15:00:00.000001"
  private val TS10WOTZ = getTimestamp(2018, 12, 31, 23, 59, 59, 999999500, null)
  private val TS10WOTZ_PGFORMAT = "2018-12-31 23:59:59.999999500"
  private val TS10WOTZ_ROUNDED = getTimestamp(2019, 1, 1, 0, 0, 0, 0, null)
  private val TS10WOTZ_ROUNDED_PGFORMAT = "2019-01-01 00:00:00"

  private val TS__WOTZ = Array(
    TS1WOTZ, TS2WOTZ, TS3WOTZ, TS4WOTZ, TS5WOTZ,
    TS6WOTZ, TS7WOTZ, TS8WOTZ, TS9WOTZ, TS10WOTZ
  )
  private val TS__WOTZ_PGFORMAT = Array(
    TS1WOTZ_PGFORMAT, TS2WOTZ_PGFORMAT, TS3WOTZ_PGFORMAT, TS4WOTZ_PGFORMAT, TS5WOTZ_PGFORMAT,
    TS6WOTZ_PGFORMAT, TS7WOTZ_PGFORMAT, TS8WOTZ_PGFORMAT, TS9WOTZ_PGFORMAT, TS10WOTZ_PGFORMAT
  )

  // Date/Time derived from WTZ timestamps
  private val tmpDate1 = new java.sql.Date(TS1WTZ.getTime)
  private val tmpTime1 = new java.sql.Time(TS1WTZ.getTime)
  private val tmpDate2 = new java.sql.Date(TS2WTZ.getTime)
  private val tmpTime2 = new java.sql.Time(TS2WTZ.getTime)
  private val tmpDate3 = new java.sql.Date(TS3WTZ.getTime)
  private val tmpTime3 = new java.sql.Time(TS3WTZ.getTime)
  private val tmpDate4 = new java.sql.Date(TS4WTZ.getTime)
  private val tmpTime4 = new java.sql.Time(TS4WTZ.getTime)

  // Date/Time derived from WOTZ timestamps
  private val tmpDate1WOTZ = new java.sql.Date(TS1WOTZ.getTime)
  private val tmpTime1WOTZ = new java.sql.Time(TS1WOTZ.getTime)
  private val tmpDate2WOTZ = new java.sql.Date(TS2WOTZ.getTime)
  private val tmpTime2WOTZ = new java.sql.Time(TS2WOTZ.getTime)
  private val tmpDate3WOTZ = new java.sql.Date(TS3WOTZ.getTime)
  private val tmpTime3WOTZ = new java.sql.Time(TS3WOTZ.getTime)
  private val tmpDate4WOTZ = new java.sql.Date(TS4WOTZ.getTime)
  private val tmpTime4WOTZ = new java.sql.Time(TS4WOTZ.getTime)
  private val tmpDate5WOTZ = new java.sql.Date(TS5WOTZ.getTime)
  private val tmpTime5WOTZ = new java.sql.Date(TS5WOTZ.getTime)
  private val tmpDate6WOTZ = new java.sql.Date(TS6WOTZ.getTime)
  private val tmpTime6WOTZ = new java.sql.Date(TS6WOTZ.getTime)
  private val tmpDate7WOTZ = new java.sql.Date(TS7WOTZ.getTime)
  private val tmpTime7WOTZ = new java.sql.Time(TS7WOTZ.getTime)
  private val tmpDate8WOTZ = new java.sql.Date(TS8WOTZ.getTime)
  private val tmpTime8WOTZ = new java.sql.Time(TS8WOTZ.getTime)
  private val tmpDate9WOTZ = new java.sql.Date(TS9WOTZ.getTime)
  private val tmpTime9WOTZ = new java.sql.Time(TS9WOTZ.getTime)
  private val tmpDate10WOTZ = new java.sql.Date(TS10WOTZ.getTime)
  private val tmpTime10WOTZ = new java.sql.Time(TS10WOTZ.getTime)

  private val TEST_DATE_TIMES: Array[java.util.Date] = Array(
    tmpDate1WOTZ, tmpDate2WOTZ, tmpDate3WOTZ, tmpDate4WOTZ, tmpDate5WOTZ,
    tmpDate6WOTZ, tmpDate7WOTZ, tmpDate8WOTZ, tmpDate9WOTZ, tmpDate10WOTZ,
    tmpTime1WOTZ, tmpTime2WOTZ, tmpTime3WOTZ, tmpTime4WOTZ, tmpTime5WOTZ,
    tmpTime6WOTZ, tmpTime7WOTZ, tmpTime8WOTZ, tmpTime9WOTZ, tmpTime10WOTZ
  )

  private def tableFixture(binaryMode: BinaryMode) = FunFixture[Connection](
    setup = { _ =>
      val c = TestUtil.openDB(binaryMode.connProps)
      TestUtil.createTable(c, TSWTZ_TABLE, "ts timestamp with time zone")
      TestUtil.createTable(c, TSWOTZ_TABLE, "ts timestamp without time zone")
      TestUtil.createTable(c, DATE_TABLE, "ts date")
      c
    },
    teardown = { c =>
      TestUtil.dropTable(c, TSWTZ_TABLE)
      TestUtil.dropTable(c, TSWOTZ_TABLE)
      TestUtil.dropTable(c, DATE_TABLE)
      TestUtil.closeDB(c)
    }
  )

  // --- Helpers ---

  private def runInfinityTests(con: Connection, table: String, value: Long): Unit =
    val cal = new GregorianCalendar()
    cal.setTimeZone(TimeZone.getTimeZone("Europe/Warsaw"))

    val strValue = if value == PGStatement.DATE_POSITIVE_INFINITY then "infinity" else "-infinity"

    val stmt = con.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL(table, s"'$strValue'"))
    stmt.close()

    val ps = con.prepareStatement(TestUtil.insertSQL(table, "?"))
    ps.setTimestamp(1, new Timestamp(value))
    ps.executeUpdate()
    ps.setTimestamp(1, new Timestamp(value), cal)
    ps.executeUpdate()
    ps.close()

    val stmt2 = con.createStatement()
    val rs = stmt2.executeQuery(s"SELECT ts FROM $table")
    while rs.next() do
      assertEquals(strValue, rs.getString(1))

      val ts = rs.getTimestamp(1)
      assertEquals(value, ts.getTime)

      val d = rs.getDate(1)
      assertEquals(value, d.getTime)

      val tscal = rs.getTimestamp(1, cal)
      assertEquals(value, tscal.getTime)
    rs.close()

    assertEquals(3, stmt2.executeUpdate(s"DELETE FROM $table"))
    stmt2.close()

  private def timestampTestWTZ(con: Connection): Unit =
    val stmt = con.createStatement()
    val rs = stmt.executeQuery(s"SELECT ts FROM $TSWTZ_TABLE")
    assertNotEquals(rs, null)

    for _ <- 0 until 3 do
      assert(rs.next())
      var t = rs.getTimestamp(1)
      assertNotEquals(t, null)
      assertEquals(TS1WTZ, t)

      assert(rs.next())
      t = rs.getTimestamp(1)
      assertNotEquals(t, null)
      assertEquals(TS2WTZ, t)

      assert(rs.next())
      t = rs.getTimestamp(1)
      assertNotEquals(t, null)
      assertEquals(TS3WTZ, t)

      assert(rs.next())
      t = rs.getTimestamp(1)
      assertNotEquals(t, null)
      assertEquals(TS4WTZ, t)

    // Testing for Date
    assert(rs.next())
    var t = rs.getTimestamp(1)
    assertNotEquals(t, null)
    assertEquals(tmpDate1.getTime, t.getTime)

    assert(rs.next())
    t = rs.getTimestamp(1)
    assertNotEquals(t, null)
    assertEquals(tmpDate2.getTime, t.getTime)

    assert(rs.next())
    t = rs.getTimestamp(1)
    assertNotEquals(t, null)
    assertEquals(tmpDate3.getTime, t.getTime)

    assert(rs.next())
    t = rs.getTimestamp(1)
    assertNotEquals(t, null)
    assertEquals(tmpDate4.getTime, t.getTime)

    // Testing for Time
    assert(rs.next())
    t = rs.getTimestamp(1)
    assertNotEquals(t, null)
    assertEquals(tmpTime1.getTime, t.getTime)

    assert(rs.next())
    t = rs.getTimestamp(1)
    assertNotEquals(t, null)
    assertEquals(tmpTime2.getTime, t.getTime)

    assert(rs.next())
    t = rs.getTimestamp(1)
    assertNotEquals(t, null)
    assertEquals(tmpTime3.getTime, t.getTime)

    assert(rs.next())
    t = rs.getTimestamp(1)
    assertNotEquals(t, null)
    assertEquals(tmpTime4.getTime, t.getTime)

    assert(!rs.next())
    rs.close()
    stmt.close()

  private def timestampTestWOTZ(con: Connection): Unit =
    val stmt = con.createStatement()
    val rs = stmt.executeQuery(s"SELECT ts FROM $TSWOTZ_TABLE")
    assertNotEquals(rs, null)

    for _ <- 0 until 3 do
      assert(rs.next())
      var t = rs.getTimestamp(1)
      assertNotEquals(t, null)
      assertEquals(TS1WOTZ, t)
      var tString = rs.getString(1)
      assertNotEquals(tString, null)
      assertEquals(TS1WOTZ_PGFORMAT, tString)

      assert(rs.next())
      t = rs.getTimestamp(1)
      assertNotEquals(t, null)
      assertEquals(TS2WOTZ, t)
      tString = rs.getString(1)
      assertNotEquals(tString, null)
      assertEquals(TS2WOTZ_PGFORMAT, tString)

      assert(rs.next())
      t = rs.getTimestamp(1)
      assertNotEquals(t, null)
      assertEquals(TS3WOTZ, t)
      tString = rs.getString(1)
      assertNotEquals(tString, null)
      assertEquals(TS3WOTZ_PGFORMAT, tString)

      assert(rs.next())
      t = rs.getTimestamp(1)
      assertNotEquals(t, null)
      assertEquals(TS4WOTZ, t)
      tString = rs.getString(1)
      assertNotEquals(tString, null)
      assertEquals(TS4WOTZ_PGFORMAT, tString)

      assert(rs.next())
      t = rs.getTimestamp(1)
      assertNotEquals(t, null)
      assertEquals(TS5WOTZ, t)
      tString = rs.getString(1)
      assertNotEquals(tString, null)
      assertEquals(TS5WOTZ_PGFORMAT, tString)

      assert(rs.next())
      t = rs.getTimestamp(1)
      assertNotEquals(t, null)
      assertEquals(TS6WOTZ, t)
      tString = rs.getString(1)
      assertNotEquals(tString, null)
      assertEquals(TS6WOTZ_PGFORMAT, tString)

      assert(rs.next())
      t = rs.getTimestamp(1)
      assertNotEquals(t, null)
      assertEquals(TS7WOTZ, t)
      tString = rs.getString(1)
      assertNotEquals(tString, null)
      assertEquals(TS7WOTZ_PGFORMAT, tString)

      assert(rs.next())
      t = rs.getTimestamp(1)
      assertNotEquals(t, null)
      assertEquals(TS8WOTZ, t)
      tString = rs.getString(1)
      assertNotEquals(tString, null)
      assertEquals(TS8WOTZ_PGFORMAT, tString)

      assert(rs.next())
      t = rs.getTimestamp(1)
      assertNotEquals(t, null)
      assertEquals(TS9WOTZ_ROUNDED, t)
      tString = rs.getString(1)
      assertNotEquals(tString, null)
      assertEquals(TS9WOTZ_ROUNDED_PGFORMAT, tString)

      assert(rs.next())
      t = rs.getTimestamp(1)
      assertNotEquals(t, null)
      assertEquals(TS10WOTZ_ROUNDED, t)
      tString = rs.getString(1)
      assertNotEquals(tString, null)
      assertEquals(TS10WOTZ_ROUNDED_PGFORMAT, tString)

    // Testing for Date/Time values
    for expected <- TEST_DATE_TIMES do
      assert(rs.next())
      val t = rs.getTimestamp(1)
      assertNotEquals(t, null)
      assertEquals(expected.getTime, t.getTime)

    assert(!rs.next())
    rs.close()
    stmt.close()

  // --- Test registrations, parameterized across BinaryMode ---

  for binaryMode <- BinaryMode.values do
    val fix = tableFixture(binaryMode)

    fix.test(s"testCalendarModification ($binaryMode)") { con =>
      val cal = Calendar.getInstance()
      val origCal = cal.clone().asInstanceOf[Calendar]
      val ps = con.prepareStatement(s"INSERT INTO $TSWOTZ_TABLE VALUES (?)")

      ps.setDate(1, new Date(0), cal)
      ps.executeUpdate()
      assertEquals(origCal, cal)

      ps.setTimestamp(1, new Timestamp(0), cal)
      ps.executeUpdate()
      assertEquals(origCal, cal)

      ps.setTime(1, new Time(0), cal)
      // Can't actually execute this one because of type mismatch,
      // but all we're really concerned about is the set call.
      assertEquals(origCal, cal)

      ps.close()
      val stmt = con.createStatement()
      val rs = stmt.executeQuery(s"SELECT ts FROM $TSWOTZ_TABLE")
      assert(rs.next())

      rs.getDate(1, cal)
      assertEquals(origCal, cal)

      rs.getTimestamp(1, cal)
      assertEquals(origCal, cal)

      rs.getTime(1, cal)
      assertEquals(origCal, cal)

      rs.close()
      stmt.close()
    }

    fix.test(s"testInfinity ($binaryMode)") { con =>
      runInfinityTests(con, TSWTZ_TABLE, PGStatement.DATE_POSITIVE_INFINITY)
      runInfinityTests(con, TSWTZ_TABLE, PGStatement.DATE_NEGATIVE_INFINITY)
      runInfinityTests(con, TSWOTZ_TABLE, PGStatement.DATE_POSITIVE_INFINITY)
      runInfinityTests(con, TSWOTZ_TABLE, PGStatement.DATE_NEGATIVE_INFINITY)
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4) then
        runInfinityTests(con, DATE_TABLE, PGStatement.DATE_POSITIVE_INFINITY)
        runInfinityTests(con, DATE_TABLE, PGStatement.DATE_NEGATIVE_INFINITY)
    }

    fix.test(s"testGetTimestampWTZ ($binaryMode)") { con =>
      assume(TestUtil.haveIntegerDateTimes(con))

      val stmt = con.createStatement()
      val tsu = con.asInstanceOf[BaseConnection].getTimestampUtils()

      // Insert the four timestamp values as raw pg format strings (3 times each)
      for _ <- 0 until 3 do
        assertEquals(1, stmt.executeUpdate(TestUtil.insertSQL(TSWTZ_TABLE, s"'$TS1WTZ_PGFORMAT'")))
        assertEquals(1, stmt.executeUpdate(TestUtil.insertSQL(TSWTZ_TABLE, s"'$TS2WTZ_PGFORMAT'")))
        assertEquals(1, stmt.executeUpdate(TestUtil.insertSQL(TSWTZ_TABLE, s"'$TS3WTZ_PGFORMAT'")))
        assertEquals(1, stmt.executeUpdate(TestUtil.insertSQL(TSWTZ_TABLE, s"'$TS4WTZ_PGFORMAT'")))

      // Insert Date and Time values via TimestampUtils
      assertEquals(1, stmt.executeUpdate(TestUtil.insertSQL(TSWTZ_TABLE,
        "'" + tsu.toString(null, new Timestamp(tmpDate1.getTime)) + "'")))
      assertEquals(1, stmt.executeUpdate(TestUtil.insertSQL(TSWTZ_TABLE,
        "'" + tsu.toString(null, new Timestamp(tmpDate2.getTime)) + "'")))
      assertEquals(1, stmt.executeUpdate(TestUtil.insertSQL(TSWTZ_TABLE,
        "'" + tsu.toString(null, new Timestamp(tmpDate3.getTime)) + "'")))
      assertEquals(1, stmt.executeUpdate(TestUtil.insertSQL(TSWTZ_TABLE,
        "'" + tsu.toString(null, new Timestamp(tmpDate4.getTime)) + "'")))
      assertEquals(1, stmt.executeUpdate(TestUtil.insertSQL(TSWTZ_TABLE,
        "'" + tsu.toString(null, new Timestamp(tmpTime1.getTime)) + "'")))
      assertEquals(1, stmt.executeUpdate(TestUtil.insertSQL(TSWTZ_TABLE,
        "'" + tsu.toString(null, new Timestamp(tmpTime2.getTime)) + "'")))
      assertEquals(1, stmt.executeUpdate(TestUtil.insertSQL(TSWTZ_TABLE,
        "'" + tsu.toString(null, new Timestamp(tmpTime3.getTime)) + "'")))
      assertEquals(1, stmt.executeUpdate(TestUtil.insertSQL(TSWTZ_TABLE,
        "'" + tsu.toString(null, new Timestamp(tmpTime4.getTime)) + "'")))

      timestampTestWTZ(con)

      assertEquals(20, stmt.executeUpdate(s"DELETE FROM $TSWTZ_TABLE"))
      stmt.close()
    }

    fix.test(s"testSetTimestampWTZ ($binaryMode)") { con =>
      assume(TestUtil.haveIntegerDateTimes(con))

      val stmt = con.createStatement()
      val pstmt = con.prepareStatement(TestUtil.insertSQL(TSWTZ_TABLE, "?"))

      pstmt.setTimestamp(1, TS1WTZ)
      assertEquals(1, pstmt.executeUpdate())
      pstmt.setTimestamp(1, TS2WTZ)
      assertEquals(1, pstmt.executeUpdate())
      pstmt.setTimestamp(1, TS3WTZ)
      assertEquals(1, pstmt.executeUpdate())
      pstmt.setTimestamp(1, TS4WTZ)
      assertEquals(1, pstmt.executeUpdate())

      // With java.sql.Timestamp via setObject
      pstmt.setObject(1, TS1WTZ, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())
      pstmt.setObject(1, TS2WTZ, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())
      pstmt.setObject(1, TS3WTZ, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())
      pstmt.setObject(1, TS4WTZ, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())

      // With Strings
      pstmt.setObject(1, TS1WTZ_PGFORMAT, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())
      pstmt.setObject(1, TS2WTZ_PGFORMAT, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())
      pstmt.setObject(1, TS3WTZ_PGFORMAT, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())
      pstmt.setObject(1, TS4WTZ_PGFORMAT, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())

      // With java.sql.Date
      pstmt.setObject(1, tmpDate1, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())
      pstmt.setObject(1, tmpDate2, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())
      pstmt.setObject(1, tmpDate3, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())
      pstmt.setObject(1, tmpDate4, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())

      // With java.sql.Time
      pstmt.setObject(1, tmpTime1, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())
      pstmt.setObject(1, tmpTime2, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())
      pstmt.setObject(1, tmpTime3, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())
      pstmt.setObject(1, tmpTime4, Types.TIMESTAMP)
      assertEquals(1, pstmt.executeUpdate())

      timestampTestWTZ(con)

      assertEquals(20, stmt.executeUpdate(s"DELETE FROM $TSWTZ_TABLE"))
      pstmt.close()
      stmt.close()
    }

    fix.test(s"testGetTimestampWOTZ ($binaryMode)") { con =>
      assume(TestUtil.haveIntegerDateTimes(con))
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4)) // Refer to #896

      val stmt = con.createStatement()
      val tsu = con.asInstanceOf[BaseConnection].getTimestampUtils()

      // Insert the ten timestamp values as raw pg format strings (3 times each)
      for _ <- 0 until 3 do
        for value <- TS__WOTZ_PGFORMAT do
          assertEquals(1, stmt.executeUpdate(TestUtil.insertSQL(TSWOTZ_TABLE, s"'$value'")))

      // Insert Date and Time values via TimestampUtils
      for date <- TEST_DATE_TIMES do
        val stringValue = "'" + tsu.toString(null, new Timestamp(date.getTime)) + "'"
        assertEquals(1, stmt.executeUpdate(TestUtil.insertSQL(TSWOTZ_TABLE, stringValue)))

      timestampTestWOTZ(con)

      assertEquals(50, stmt.executeUpdate(s"DELETE FROM $TSWOTZ_TABLE"))
      stmt.close()
    }

    fix.test(s"testSetTimestampWOTZ ($binaryMode)") { con =>
      assume(TestUtil.haveIntegerDateTimes(con))
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4)) // Refer to #896

      val stmt = con.createStatement()
      val pstmt = con.prepareStatement(TestUtil.insertSQL(TSWOTZ_TABLE, "?"))

      for ts <- TS__WOTZ do
        pstmt.setTimestamp(1, ts)
        assertEquals(1, pstmt.executeUpdate())

      // With java.sql.Timestamp via setObject
      for ts <- TS__WOTZ do
        pstmt.setObject(1, ts, Types.TIMESTAMP)
        assertEquals(1, pstmt.executeUpdate())

      // With Strings
      for value <- TS__WOTZ_PGFORMAT do
        pstmt.setObject(1, value, Types.TIMESTAMP)
        assertEquals(1, pstmt.executeUpdate())

      // With java.sql.Date, java.sql.Time
      for date <- TEST_DATE_TIMES do
        pstmt.setObject(1, date, Types.TIMESTAMP)
        assertEquals(1, pstmt.executeUpdate())

      timestampTestWOTZ(con)

      assertEquals(50, stmt.executeUpdate(s"DELETE FROM $TSWOTZ_TABLE"))
      pstmt.close()
      stmt.close()
    }

    fix.test(s"testJavaTimestampFromSQLTime ($binaryMode)") { con =>
      val st = con.createStatement()
      val rs = st.executeQuery(
        "SELECT '00:00:05.123456'::time as t, '1970-01-01 00:00:05.123456'::timestamp as ts, " +
        "'00:00:05.123456 +0300'::time with time zone as tz, '1970-01-01 00:00:05.123456 +0300'::timestamp with time zone as tstz"
      )
      rs.next()
      val t = rs.getTimestamp("t")
      val ts = rs.getTimestamp("ts")
      val tz = rs.getTimestamp("tz")
      val tstz = rs.getTimestamp("tstz")

      val desiredNanos: Integer = 123456000
      val tNanos: Integer = t.getNanos
      val tzNanos: Integer = tz.getNanos

      assertEquals(desiredNanos, tNanos, "Time should be microsecond-accurate")
      assertEquals(desiredNanos, tzNanos, "Time with time zone should be microsecond-accurate")
      assertEquals(ts, t, "Unix epoch timestamp and Time should match")
      assertEquals(tstz, tz, "Unix epoch timestamp with time zone and time with time zone should match")

      rs.close()
      st.close()
    }
