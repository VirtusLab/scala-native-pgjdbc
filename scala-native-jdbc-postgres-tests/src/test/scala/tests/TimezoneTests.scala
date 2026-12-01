/*
 * Copyright (c) 2005, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, Date, PreparedStatement, ResultSet, Statement, Time, Timestamp}
import java.text.SimpleDateFormat
import java.util.{Calendar, TimeZone}

/**
 * Ported from pgjdbc's TimezoneTest.java.
 *
 * Tests time and date types with calendars involved across different
 * timezone configurations. Connection uses prepareThreshold=1 so that
 * the second iteration of the PREPARE_THRESHOLD loop uses binary transfer.
 */
class TimezoneTests extends munit.FunSuite:

  private val DAY = 24 * 3600 * 1000
  private val PREPARE_THRESHOLD = 2

  private val saveTZ = TimeZone.getDefault

  private val cUTC = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
  private val cGMT03 = Calendar.getInstance(TimeZone.getTimeZone("GMT+03"))
  private val cGMT05 = Calendar.getInstance(TimeZone.getTimeZone("GMT-05"))
  private val cGMT13 = Calendar.getInstance(TimeZone.getTimeZone("GMT+13"))

  private val tzFixture = FunFixture[Connection](
    setup = { _ =>
      // Set JVM default timezone before connecting (GMT+01)
      TimeZone.setDefault(TimeZone.getTimeZone("GMT+01"))
      val props = new java.util.Properties()
      props.setProperty("prepareThreshold", "1")
      val con = TestUtil.openDB(props)
      TestUtil.createTable(con, "testtimezone",
        "seq int4, tstz timestamp with time zone, ts timestamp without time zone, " +
        "t time without time zone, tz time with time zone, d date")
      // "gmt-3" is 3 hours ahead of GMT → produces +03 timestamptz output
      con.createStatement().executeUpdate("SET timezone = 'gmt-3'")
      con
    },
    teardown = { con =>
      TestUtil.dropTable(con, "testtimezone")
      TestUtil.closeDB(con)
    }
  )

  override def afterAll(): Unit =
    // Restore default timezone saved before any test modified it
    TimeZone.setDefault(saveTZ)

  /** Opens a second connection, sets UTC timezone, and verifies raw database contents. */
  private def checkDatabaseContents(query: String, correct: Array[Array[String]]): Unit =
    val con2 = TestUtil.openDB()
    val s = con2.createStatement()
    assert(!s.execute("SET time zone 'UTC'"))
    assert(s.execute(query))
    val rs = s.getResultSet
    for j <- correct.indices do
      assert(rs.next(), s"Expected row ${j + 1}")
      for i <- correct(j).indices do
        assertEquals(rs.getString(i + 1), correct(j)(i), s"On row ${j + 1}, column ${i + 1}")
    assert(!rs.next())
    rs.close()
    s.close()
    con2.close()

  private def checkDatabaseContents(query: String, correct: Array[String]): Unit =
    checkDatabaseContents(query, Array(correct))

  private def normalizeTimeOfDayPart(t: Timestamp, tz: Calendar): Timestamp =
    new Timestamp(normalizeTimeOfDayPartMillis(t.getTime, tz.getTimeZone))

  private def normalizeTimeOfDayPartMillis(t: Long, tz: TimeZone): Long =
    var millis = t
    val low = -tz.getOffset(millis)
    val high = low + DAY
    if millis < low then
      while millis < low do millis += DAY
    else if millis >= high then
      while millis > high do millis -= DAY
    millis

  tzFixture.test("getTimestamp") { con =>
    con.createStatement().executeUpdate(
      "INSERT INTO testtimezone(tstz,ts,t,tz,d) VALUES(" +
      "'2005-01-01 15:00:00 +0300', '2005-01-01 15:00:00', '15:00:00', '15:00:00 +0300', '2005-01-01')")

    for i <- 0 until PREPARE_THRESHOLD do
      val ps = con.prepareStatement("SELECT tstz,ts,t,tz,d FROM testtimezone")
      val rs = ps.executeQuery()
      assert(rs.next())

      checkDatabaseContents(
        "SELECT tstz::text,ts::text,t::text,tz::text,d::text FROM testtimezone",
        Array("2005-01-01 12:00:00+00", "2005-01-01 15:00:00", "15:00:00", "15:00:00+03", "2005-01-01"))

      // timestamptz: 2005-01-01 15:00:00+03
      var ts = rs.getTimestamp(1)
      assertEquals(1104580800000L, ts.getTime) // 2005-01-01 12:00:00 UTC
      ts = rs.getTimestamp(1, cUTC)
      assertEquals(1104580800000L, ts.getTime)
      ts = rs.getTimestamp(1, cGMT03)
      assertEquals(1104580800000L, ts.getTime)
      ts = rs.getTimestamp(1, cGMT05)
      assertEquals(1104580800000L, ts.getTime)
      ts = rs.getTimestamp(1, cGMT13)
      assertEquals(1104580800000L, ts.getTime)
      assertEquals("2005-01-01 15:00:00+03", rs.getString(1))

      // timestamp: 2005-01-01 15:00:00
      ts = rs.getTimestamp(2) // Convert to +0100
      assertEquals(1104588000000L, ts.getTime) // 2005-01-01 15:00:00 +0100
      ts = rs.getTimestamp(2, cUTC)
      assertEquals(1104591600000L, ts.getTime) // 2005-01-01 15:00:00 +0000
      ts = rs.getTimestamp(2, cGMT03)
      assertEquals(1104580800000L, ts.getTime) // 2005-01-01 15:00:00 +0300
      ts = rs.getTimestamp(2, cGMT05)
      assertEquals(1104609600000L, ts.getTime) // 2005-01-01 15:00:00 -0500
      ts = rs.getTimestamp(2, cGMT13)
      assertEquals(1104544800000L, ts.getTime) // 2005-01-01 15:00:00 +1300
      assertEquals("2005-01-01 15:00:00", rs.getString(2))

      // time: 15:00:00
      ts = rs.getTimestamp(3)
      assertEquals(50400000L, ts.getTime) // 1970-01-01 15:00:00 +0100
      ts = rs.getTimestamp(3, cUTC)
      assertEquals(54000000L, ts.getTime)
      ts = rs.getTimestamp(3, cGMT03)
      assertEquals(43200000L, ts.getTime)
      ts = rs.getTimestamp(3, cGMT05)
      assertEquals(72000000L, ts.getTime)
      ts = rs.getTimestamp(3, cGMT13)
      assertEquals(7200000L, ts.getTime)
      assertEquals("15:00:00", rs.getString(3))

      // timetz: 15:00:00+03
      ts = rs.getTimestamp(4)
      assertEquals(43200000L, ts.getTime) // 1970-01-01 15:00:00 +0300 → 12:00:00 UTC
      ts = rs.getTimestamp(4, cUTC)
      assertEquals(43200000L, ts.getTime)
      ts = rs.getTimestamp(4, cGMT03)
      assertEquals(43200000L, ts.getTime)
      ts = rs.getTimestamp(4, cGMT05)
      assertEquals(43200000L, ts.getTime)
      ts = rs.getTimestamp(4, cGMT13)
      assertEquals(43200000L, ts.getTime)
      assertEquals("15:00:00+03", rs.getString(4))

      // date: 2005-01-01
      ts = rs.getTimestamp(5)
      assertEquals(1104534000000L, ts.getTime) // 2005-01-01 00:00:00 +0100
      ts = rs.getTimestamp(5, cUTC)
      assertEquals(1104537600000L, ts.getTime)
      ts = rs.getTimestamp(5, cGMT03)
      assertEquals(1104526800000L, ts.getTime)
      ts = rs.getTimestamp(5, cGMT05)
      assertEquals(1104555600000L, ts.getTime)
      ts = rs.getTimestamp(5, cGMT13)
      assertEquals(1104490800000L, ts.getTime)
      assertEquals("2005-01-01", rs.getString(5))

      assert(!rs.next())
      ps.close()
  }

  tzFixture.test("getDate") { con =>
    con.createStatement().executeUpdate(
      "INSERT INTO testtimezone(tstz,ts,d) VALUES(" +
      "'2005-01-01 15:00:00 +0300', '2005-01-01 15:00:00', '2005-01-01')")

    val ps = con.prepareStatement("SELECT tstz,ts,d FROM testtimezone")
    for i <- 0 until PREPARE_THRESHOLD do
      val rs = ps.executeQuery()
      assert(rs.next())

      checkDatabaseContents(
        "SELECT tstz::text,ts::text,d::text FROM testtimezone",
        Array("2005-01-01 12:00:00+00", "2005-01-01 15:00:00", "2005-01-01"))

      // timestamptz: 2005-01-01 15:00:00+03
      var d = rs.getDate(1) // 2005-01-01 13:00:00 +0100 → 2005-01-01 00:00:00 +0100
      assertEquals(1104534000000L, d.getTime)
      d = rs.getDate(1, cUTC)
      assertEquals(1104537600000L, d.getTime)
      d = rs.getDate(1, cGMT03)
      assertEquals(1104526800000L, d.getTime)
      d = rs.getDate(1, cGMT05)
      assertEquals(1104555600000L, d.getTime)
      d = rs.getDate(1, cGMT13) // 2005-01-02 01:00:00 +1300 → 2005-01-02 00:00:00 +1300
      assertEquals(1104577200000L, d.getTime)

      // timestamp: 2005-01-01 15:00:00
      d = rs.getDate(2)
      assertEquals(1104534000000L, d.getTime)
      d = rs.getDate(2, cUTC)
      assertEquals(1104537600000L, d.getTime)
      d = rs.getDate(2, cGMT03)
      assertEquals(1104526800000L, d.getTime)
      d = rs.getDate(2, cGMT05)
      assertEquals(1104555600000L, d.getTime)
      d = rs.getDate(2, cGMT13)
      assertEquals(1104490800000L, d.getTime)

      // date: 2005-01-01
      d = rs.getDate(3)
      assertEquals(1104534000000L, d.getTime)
      d = rs.getDate(3, cUTC)
      assertEquals(1104537600000L, d.getTime)
      d = rs.getDate(3, cGMT03)
      assertEquals(1104526800000L, d.getTime)
      d = rs.getDate(3, cGMT05)
      assertEquals(1104555600000L, d.getTime)
      d = rs.getDate(3, cGMT13)
      assertEquals(1104490800000L, d.getTime)

      assert(!rs.next())
      rs.close()
    ps.close()
  }

  tzFixture.test("getTime") { con =>
    con.createStatement().executeUpdate(
      "INSERT INTO testtimezone(tstz,ts,t,tz) VALUES(" +
      "'2005-01-01 15:00:00 +0300', '2005-01-01 15:00:00', '15:00:00', '15:00:00 +0300')")

    val ps = con.prepareStatement("SELECT tstz,ts,t,tz FROM testtimezone")
    for i <- 0 until PREPARE_THRESHOLD do
      val rs = ps.executeQuery()
      assert(rs.next())
      checkDatabaseContents(
        "SELECT tstz::text,ts::text,t::text,tz::text,d::text FROM testtimezone",
        Array("2005-01-01 12:00:00+00", "2005-01-01 15:00:00", "15:00:00", "15:00:00+03"))

      // timestamptz: 2005-01-01 15:00:00+03
      var t = rs.getTime(1)
      assertEquals(43200000L, t.getTime)
      t = rs.getTime(1, cUTC)
      assertEquals(43200000L, t.getTime)
      t = rs.getTime(1, cGMT03)
      assertEquals(43200000L, t.getTime)
      t = rs.getTime(1, cGMT05)
      assertEquals(43200000L, t.getTime)
      t = rs.getTime(1, cGMT13)
      assertEquals(43200000L, t.getTime)

      // timestamp: 2005-01-01 15:00:00
      t = rs.getTime(2)
      assertEquals(50400000L, t.getTime) // 1970-01-01 15:00:00 +0100
      t = rs.getTime(2, cUTC)
      assertEquals(54000000L, t.getTime)
      t = rs.getTime(2, cGMT03)
      assertEquals(43200000L, t.getTime)
      t = rs.getTime(2, cGMT05)
      assertEquals(72000000L, t.getTime)
      t = rs.getTime(2, cGMT13)
      assertEquals(7200000L, t.getTime)

      // time: 15:00:00
      t = rs.getTime(3)
      assertEquals(50400000L, t.getTime)
      t = rs.getTime(3, cUTC)
      assertEquals(54000000L, t.getTime)
      t = rs.getTime(3, cGMT03)
      assertEquals(43200000L, t.getTime)
      t = rs.getTime(3, cGMT05)
      assertEquals(72000000L, t.getTime)
      t = rs.getTime(3, cGMT13)
      assertEquals(7200000L, t.getTime)

      // timetz: 15:00:00+03
      t = rs.getTime(4)
      assertEquals(43200000L, t.getTime)
      t = rs.getTime(4, cUTC)
      assertEquals(43200000L, t.getTime)
      t = rs.getTime(4, cGMT03)
      assertEquals(43200000L, t.getTime)
      t = rs.getTime(4, cGMT05)
      assertEquals(43200000L, t.getTime)
      t = rs.getTime(4, cGMT13)
      assertEquals(43200000L, t.getTime)

      rs.close()
    ps.close()
  }

  tzFixture.test("setTimestampOnTime") { con =>
    for i <- 0 until PREPARE_THRESHOLD do
      con.createStatement().execute("DELETE FROM testtimezone")
      val insertTimestamp = con.prepareStatement("INSERT INTO testtimezone(seq,t) VALUES (?,?)")
      var seq = 1

      val instant = new Timestamp(1104580800000L) // 2005-01-01 12:00:00 UTC
      val instantTime = new Timestamp(instant.getTime % DAY)

      // +0100 (JVM default)
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setTimestamp(2, instant) // 13:00:00
      insertTimestamp.executeUpdate()

      // UTC
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setTimestamp(2, instant, cUTC) // 12:00:00
      insertTimestamp.executeUpdate()

      // +0300
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setTimestamp(2, instant, cGMT03) // 15:00:00
      insertTimestamp.executeUpdate()

      // -0500
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setTimestamp(2, instant, cGMT05) // 07:00:00
      insertTimestamp.executeUpdate()

      // +1300
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setTimestamp(2, instant, cGMT13) // 01:00:00
      insertTimestamp.executeUpdate()

      insertTimestamp.close()

      checkDatabaseContents(
        "SELECT seq::text,t::text FROM testtimezone ORDER BY seq",
        Array(
          Array("1", "13:00:00"), Array("2", "12:00:00"),
          Array("3", "15:00:00"), Array("4", "07:00:00"),
          Array("5", "01:00:00")))

      seq = 1
      val ps = con.prepareStatement("SELECT seq,t FROM testtimezone ORDER BY seq")
      val rs = ps.executeQuery()

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(instantTime, rs.getTimestamp(2))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(instantTime, rs.getTimestamp(2, cUTC))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(instantTime, rs.getTimestamp(2, cGMT03))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(instantTime, rs.getTimestamp(2, cGMT05))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(normalizeTimeOfDayPart(instantTime, cGMT13), rs.getTimestamp(2, cGMT13))

      assert(!rs.next())
      ps.close()
  }

  tzFixture.test("setTimestamp") { con =>
    for i <- 0 until PREPARE_THRESHOLD do
      con.createStatement().execute("DELETE FROM testtimezone")
      val insertTimestamp =
        con.prepareStatement("INSERT INTO testtimezone(seq,tstz,ts,tz,d) VALUES (?,?,?,?,?)")
      var seq = 1

      val instant = new Timestamp(1104580800000L) // 2005-01-01 12:00:00 UTC
      val instantTime = new Timestamp(instant.getTime % DAY)
      val instantDateJVM = new Timestamp(
        instant.getTime - (instant.getTime % DAY) - TimeZone.getDefault.getRawOffset)
      val instantDateUTC = new Timestamp(
        instant.getTime - (instant.getTime % DAY) - cUTC.getTimeZone.getRawOffset)
      val instantDateGMT03 = new Timestamp(
        instant.getTime - (instant.getTime % DAY) - cGMT03.getTimeZone.getRawOffset)
      val instantDateGMT05 = new Timestamp(
        instant.getTime - (instant.getTime % DAY) - cGMT05.getTimeZone.getRawOffset)
      val instantDateGMT13 = new Timestamp(
        instant.getTime - (instant.getTime % DAY) - cGMT13.getTimeZone.getRawOffset + DAY)

      // +0100 (JVM default)
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setTimestamp(2, instant)
      insertTimestamp.setTimestamp(3, instant)
      insertTimestamp.setTimestamp(4, instant)
      insertTimestamp.setTimestamp(5, instant)
      insertTimestamp.executeUpdate()

      // UTC
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setTimestamp(2, instant, cUTC)
      insertTimestamp.setTimestamp(3, instant, cUTC)
      insertTimestamp.setTimestamp(4, instant, cUTC)
      insertTimestamp.setTimestamp(5, instant, cUTC)
      insertTimestamp.executeUpdate()

      // +0300
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setTimestamp(2, instant, cGMT03)
      insertTimestamp.setTimestamp(3, instant, cGMT03)
      insertTimestamp.setTimestamp(4, instant, cGMT03)
      insertTimestamp.setTimestamp(5, instant, cGMT03)
      insertTimestamp.executeUpdate()

      // -0500
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setTimestamp(2, instant, cGMT05)
      insertTimestamp.setTimestamp(3, instant, cGMT05)
      insertTimestamp.setTimestamp(4, instant, cGMT05)
      insertTimestamp.setTimestamp(5, instant, cGMT05)
      insertTimestamp.executeUpdate()

      // +1300
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setTimestamp(2, instant, cGMT13)
      insertTimestamp.setTimestamp(3, instant, cGMT13)
      insertTimestamp.setTimestamp(4, instant, cGMT13)
      insertTimestamp.setTimestamp(5, instant, cGMT13)
      insertTimestamp.executeUpdate()

      insertTimestamp.close()

      checkDatabaseContents(
        "SELECT seq::text,tstz::text,ts::text,tz::text,d::text FROM testtimezone ORDER BY seq",
        Array(
          Array("1", "2005-01-01 12:00:00+00", "2005-01-01 13:00:00", "13:00:00+01", "2005-01-01"),
          Array("2", "2005-01-01 12:00:00+00", "2005-01-01 12:00:00", "12:00:00+00", "2005-01-01"),
          Array("3", "2005-01-01 12:00:00+00", "2005-01-01 15:00:00", "15:00:00+03", "2005-01-01"),
          Array("4", "2005-01-01 12:00:00+00", "2005-01-01 07:00:00", "07:00:00-05", "2005-01-01"),
          Array("5", "2005-01-01 12:00:00+00", "2005-01-02 01:00:00", "01:00:00+13", "2005-01-02")))

      seq = 1
      val ps = con.prepareStatement("SELECT seq,tstz,ts,tz,d FROM testtimezone ORDER BY seq")
      val rs = ps.executeQuery()

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(instant, rs.getTimestamp(2))
      assertEquals(instant, rs.getTimestamp(3))
      assertEquals(instantTime, rs.getTimestamp(4))
      assertEquals(instantDateJVM, rs.getTimestamp(5))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(instant, rs.getTimestamp(2, cUTC))
      assertEquals(instant, rs.getTimestamp(3, cUTC))
      assertEquals(instantTime, rs.getTimestamp(4, cUTC))
      assertEquals(instantDateUTC, rs.getTimestamp(5, cUTC))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(instant, rs.getTimestamp(2, cGMT03))
      assertEquals(instant, rs.getTimestamp(3, cGMT03))
      assertEquals(instantTime, rs.getTimestamp(4, cGMT03))
      assertEquals(instantDateGMT03, rs.getTimestamp(5, cGMT03))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(instant, rs.getTimestamp(2, cGMT05))
      assertEquals(instant, rs.getTimestamp(3, cGMT05))
      assertEquals(instantTime, rs.getTimestamp(4, cGMT05))
      assertEquals(instantDateGMT05, rs.getTimestamp(5, cGMT05))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(instant, rs.getTimestamp(2, cGMT13))
      assertEquals(instant, rs.getTimestamp(3, cGMT13))
      assertEquals(normalizeTimeOfDayPart(instantTime, cGMT13), rs.getTimestamp(4, cGMT13))
      assertEquals(instantDateGMT13, rs.getTimestamp(5, cGMT13))

      assert(!rs.next())
      ps.close()
  }

  tzFixture.test("setDate") { con =>
    for i <- 0 until PREPARE_THRESHOLD do
      con.createStatement().execute("DELETE FROM testtimezone")
      val insertTimestamp =
        con.prepareStatement("INSERT INTO testtimezone(seq,tstz,ts,d) VALUES (?,?,?,?)")
      var seq = 1

      // +0100 (JVM default)
      val dJVM = new Date(1104534000000L) // 2005-01-01 00:00:00 +0100
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setDate(2, dJVM)
      insertTimestamp.setDate(3, dJVM)
      insertTimestamp.setDate(4, dJVM)
      insertTimestamp.executeUpdate()

      // UTC
      val dUTC = new Date(1104537600000L) // 2005-01-01 00:00:00 +0000
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setDate(2, dUTC, cUTC)
      insertTimestamp.setDate(3, dUTC, cUTC)
      insertTimestamp.setDate(4, dUTC, cUTC)
      insertTimestamp.executeUpdate()

      // +0300
      val dGMT03 = new Date(1104526800000L) // 2005-01-01 00:00:00 +0300
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setDate(2, dGMT03, cGMT03)
      insertTimestamp.setDate(3, dGMT03, cGMT03)
      insertTimestamp.setDate(4, dGMT03, cGMT03)
      insertTimestamp.executeUpdate()

      // -0500
      val dGMT05 = new Date(1104555600000L) // 2005-01-01 00:00:00 -0500
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setDate(2, dGMT05, cGMT05)
      insertTimestamp.setDate(3, dGMT05, cGMT05)
      insertTimestamp.setDate(4, dGMT05, cGMT05)
      insertTimestamp.executeUpdate()

      // +1300
      val dGMT13 = new Date(1104490800000L) // 2005-01-01 00:00:00 +1300
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setDate(2, dGMT13, cGMT13)
      insertTimestamp.setDate(3, dGMT13, cGMT13)
      insertTimestamp.setDate(4, dGMT13, cGMT13)
      insertTimestamp.executeUpdate()

      insertTimestamp.close()

      checkDatabaseContents(
        "SELECT seq::text,tstz::text,ts::text,d::text FROM testtimezone ORDER BY seq",
        Array(
          Array("1", "2004-12-31 23:00:00+00", "2005-01-01 00:00:00", "2005-01-01"),
          Array("2", "2005-01-01 00:00:00+00", "2005-01-01 00:00:00", "2005-01-01"),
          Array("3", "2004-12-31 21:00:00+00", "2005-01-01 00:00:00", "2005-01-01"),
          Array("4", "2005-01-01 05:00:00+00", "2005-01-01 00:00:00", "2005-01-01"),
          Array("5", "2004-12-31 11:00:00+00", "2005-01-01 00:00:00", "2005-01-01")))

      seq = 1
      val ps = con.prepareStatement("SELECT seq,tstz,ts,d FROM testtimezone ORDER BY seq")
      val rs = ps.executeQuery()

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(dJVM, rs.getDate(2))
      assertEquals(dJVM, rs.getDate(3))
      assertEquals(dJVM, rs.getDate(4))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(dUTC, rs.getDate(2, cUTC))
      assertEquals(dUTC, rs.getDate(3, cUTC))
      assertEquals(dUTC, rs.getDate(4, cUTC))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(dGMT03, rs.getDate(2, cGMT03))
      assertEquals(dGMT03, rs.getDate(3, cGMT03))
      assertEquals(dGMT03, rs.getDate(4, cGMT03))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(dGMT05, rs.getDate(2, cGMT05))
      assertEquals(dGMT05, rs.getDate(3, cGMT05))
      assertEquals(dGMT05, rs.getDate(4, cGMT05))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(dGMT13, rs.getDate(2, cGMT13))
      assertEquals(dGMT13, rs.getDate(3, cGMT13))
      assertEquals(dGMT13, rs.getDate(4, cGMT13))

      assert(!rs.next())
      ps.close()
  }

  tzFixture.test("setTime") { con =>
    for i <- 0 until PREPARE_THRESHOLD do
      con.createStatement().execute("DELETE FROM testtimezone")
      val insertTimestamp =
        con.prepareStatement("INSERT INTO testtimezone(seq,t,tz) VALUES (?,?,?)")
      var seq = 1

      // +0100 (JVM default)
      val tJVM = new Time(50400000L) // 1970-01-01 15:00:00 +0100
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setTime(2, tJVM)
      insertTimestamp.setTime(3, tJVM)
      insertTimestamp.executeUpdate()

      // UTC
      val tUTC = new Time(54000000L) // 1970-01-01 15:00:00 +0000
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setTime(2, tUTC, cUTC)
      insertTimestamp.setTime(3, tUTC, cUTC)
      insertTimestamp.executeUpdate()

      // +0300
      val tGMT03 = new Time(43200000L) // 1970-01-01 15:00:00 +0300
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setTime(2, tGMT03, cGMT03)
      insertTimestamp.setTime(3, tGMT03, cGMT03)
      insertTimestamp.executeUpdate()

      // -0500
      val tGMT05 = new Time(72000000L) // 1970-01-01 15:00:00 -0500
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setTime(2, tGMT05, cGMT05)
      insertTimestamp.setTime(3, tGMT05, cGMT05)
      insertTimestamp.executeUpdate()

      // +1300
      val tGMT13 = new Time(7200000L) // 1970-01-01 15:00:00 +1300
      insertTimestamp.setInt(1, seq); seq += 1
      insertTimestamp.setTime(2, tGMT13, cGMT13)
      insertTimestamp.setTime(3, tGMT13, cGMT13)
      insertTimestamp.executeUpdate()

      insertTimestamp.close()

      checkDatabaseContents(
        "SELECT seq::text,t::text,tz::text FROM testtimezone ORDER BY seq",
        Array(
          Array("1", "15:00:00", "15:00:00+01"),
          Array("2", "15:00:00", "15:00:00+00"),
          Array("3", "15:00:00", "15:00:00+03"),
          Array("4", "15:00:00", "15:00:00-05"),
          Array("5", "15:00:00", "15:00:00+13")))

      seq = 1
      val ps = con.prepareStatement("SELECT seq,t,tz FROM testtimezone ORDER BY seq")
      val rs = ps.executeQuery()

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(tJVM, rs.getTime(2))
      assertEquals(tJVM, rs.getTime(3))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(tUTC, rs.getTime(2, cUTC))
      assertEquals(tUTC, rs.getTime(3, cUTC))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(tGMT03, rs.getTime(2, cGMT03))
      assertEquals(tGMT03, rs.getTime(3, cGMT03))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(tGMT05, rs.getTime(2, cGMT05))
      assertEquals(tGMT05, rs.getTime(3, cGMT05))

      assert(rs.next())
      assertEquals(seq, rs.getInt(1)); seq += 1
      assertEquals(tGMT13, rs.getTime(2, cGMT13))
      assertEquals(tGMT13, rs.getTime(3, cGMT13))

      assert(!rs.next())
      ps.close()
  }

  tzFixture.test("halfHourTimezone") { con =>
    val stmt = con.createStatement()
    stmt.execute("SET TimeZone = 'GMT+3:30'")
    for i <- 0 until PREPARE_THRESHOLD do
      val ps = con.prepareStatement("SELECT '1969-12-31 20:30:00'::timestamptz")
      val rs = ps.executeQuery()
      assert(rs.next())
      assertEquals(0L, rs.getTimestamp(1).getTime)
      ps.close()
  }

  tzFixture.test("timezoneWithSeconds") { con =>
    val stmt = con.createStatement()
    stmt.execute("SET TimeZone = 'Europe/Paris'")
    for i <- 0 until PREPARE_THRESHOLD do
      val ps = con.prepareStatement("SELECT '1920-01-01'::timestamptz")
      val rs = ps.executeQuery()
      rs.next()
      assertEquals(-1577923200000L, rs.getTimestamp(1).getTime)
      ps.close()
  }

  private def setTimeTo00_00_00(timestamp: String): String =
    timestamp.substring(0, 11) + "00:00:00"

  private def localTimestamps(con: Connection, timeZone: String): Unit =
    TimeZone.setDefault(TimeZone.getTimeZone(timeZone))

    val testDateFormat = "yyyy-MM-dd HH:mm:ss"
    val datesToTest = List(
      "2015-09-03 12:00:00", "2015-06-30 23:59:58",
      "1997-06-30 23:59:59", "1997-07-01 00:00:00",
      "2012-06-30 23:59:59", "2012-07-01 00:00:00",
      "2015-06-30 23:59:59", "2015-07-01 00:00:00",
      "2005-12-31 23:59:59", "2006-01-01 00:00:00",
      "2008-12-31 23:59:59", "2009-01-01 00:00:00",
      "2015-06-30 23:59:60", "2015-07-31 00:00:00",
      "2015-07-31 00:00:01",
      // On 2000-03-26 02:00:00 Moscow went to DST
      "2000-03-26 01:59:59", "2000-03-26 02:00:00", "2000-03-26 02:00:01",
      "2000-03-26 02:59:59", "2000-03-26 03:00:00", "2000-03-26 03:00:01",
      "2000-03-26 03:59:59", "2000-03-26 04:00:00", "2000-03-26 04:00:01",
      // Pre-1970 date
      "1950-07-20 02:00:00",
      // On 2000-10-29 03:00:00 Moscow went to regular time
      "2000-10-29 01:59:59", "2000-10-29 02:00:00", "2000-10-29 02:00:01",
      "2000-10-29 02:59:59", "2000-10-29 03:00:00", "2000-10-29 03:00:01",
      "2000-10-29 03:59:59", "2000-10-29 04:00:00", "2000-10-29 04:00:01"
    )

    con.createStatement().execute("DELETE FROM testtimezone")
    val stmt = con.createStatement()

    for (date, i) <- datesToTest.zipWithIndex do
      stmt.execute(
        s"INSERT INTO testtimezone (ts, d, seq) VALUES ('$date', '${setTimeTo00_00_00(date)}', $i)")

    // Different timezone test should have different sql text, so we test both text and binary modes
    val pstmt = con.prepareStatement(s"SELECT ts, d FROM testtimezone ORDER BY seq /*$timeZone*/")
    val expectedTimestamp = Calendar.getInstance()
    val sdf = new SimpleDateFormat(testDateFormat)

    for i <- 0 until PREPARE_THRESHOLD do
      val rs = pstmt.executeQuery()
      var j = 0
      while rs.next() do
        val testDate = datesToTest(j)
        val getDate = rs.getDate(1)
        val getDateFromDateColumn = rs.getDate(2)
        val getTimestamp = rs.getTimestamp(1)
        val getString = rs.getString(1)
        val getTime = rs.getTime(1)
        expectedTimestamp.setTime(sdf.parse(testDate))

        assertEquals(
          sdf.format(expectedTimestamp.getTimeInMillis), sdf.format(getTimestamp),
          s"getTimestamp: $testDate, timeZone: $timeZone")

        assertEquals(
          sdf.format(expectedTimestamp.getTimeInMillis), sdf.format(sdf.parse(getString)),
          s"getString: $testDate, timeZone: $timeZone")

        expectedTimestamp.set(Calendar.HOUR_OF_DAY, 0)
        expectedTimestamp.set(Calendar.MINUTE, 0)
        expectedTimestamp.set(Calendar.SECOND, 0)

        assertEquals(
          sdf.format(expectedTimestamp.getTimeInMillis), sdf.format(getDate),
          s"TIMESTAMP -> getDate: $testDate, timeZone: $timeZone")

        var expectedDateFromDateColumn = setTimeTo00_00_00(testDate)
        if timeZone == "Atlantic/Azores" && testDate.startsWith("2000-03-26") then
          // Atlantic/Azores does not have 2000-03-26 00:00:00 due to DST
          expectedDateFromDateColumn = "2000-03-26 01:00:00"

        assertEquals(
          expectedDateFromDateColumn, sdf.format(getDateFromDateColumn),
          s"DATE -> getDate: $expectedDateFromDateColumn, timeZone: $timeZone")

        expectedTimestamp.setTime(sdf.parse(testDate))
        expectedTimestamp.set(Calendar.YEAR, 1970)
        expectedTimestamp.set(Calendar.MONTH, 0)
        expectedTimestamp.set(Calendar.DAY_OF_MONTH, 1)

        assertEquals(
          sdf.format(expectedTimestamp.getTimeInMillis), sdf.format(getTime),
          s"getTime: $testDate, timeZone: $timeZone")

        j += 1
      rs.close()
    pstmt.close()

  for i <- -12 to 13 do
    val tz = f"GMT$i%+03d"
    tzFixture.test(s"localTimestampsInNonDSTZones ($tz)") { con =>
      localTimestamps(con, tz)
    }

  for tz <- List("Africa/Casablanca", "Atlantic/Azores", "Europe/Moscow",
                  "Pacific/Apia", "Pacific/Niue", "America/Adak") do
    tzFixture.test(s"localTimestamps ($tz)") { con =>
      localTimestamps(con, tz)
    }
