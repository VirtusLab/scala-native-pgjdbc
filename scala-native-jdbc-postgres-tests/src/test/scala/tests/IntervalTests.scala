/*
 * Copyright (c) 2005, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.util.{Calendar, Date, GregorianCalendar, Locale}
import java.util.concurrent.ThreadLocalRandom

import org.postgresql.util.PGInterval

/**
 * Ported from pgjdbc's IntervalTest.java.
 */
class IntervalTests extends BaseTest:

  private def makeDate(y: Int, m: Int, d: Int): java.sql.Date =
    new java.sql.Date(y - 1900, m - 1, d)

  private def getStartCalendar(): Calendar =
    val cal = new GregorianCalendar()
    cal.set(Calendar.YEAR, 2005)
    cal.set(Calendar.MONTH, 4)
    cal.set(Calendar.DAY_OF_MONTH, 29)
    cal.set(Calendar.HOUR_OF_DAY, 15)
    cal.set(Calendar.MINUTE, 35)
    cal.set(Calendar.SECOND, 42)
    cal.set(Calendar.MILLISECOND, 100)
    cal

  private def assertIntervalGetValue(years: Int, months: Int, days: Int, hours: Int, minutes: Int, seconds: Double): Unit =
    val original = new PGInterval(years, months, days, hours, minutes, seconds)
    assertPGIntervalSeconds(original, seconds)
    val copy = new PGInterval(original.getValue())
    assertEquals(
      copy, original,
      s"years: $years, months: $months, days: $days, hours: $hours, minutes: $minutes, seconds: $seconds" +
        s"; Copy: years: ${copy.getYears()}, months: ${copy.getMonths()}, days: ${copy.getDays()}" +
        s", hours: ${copy.getHours()}, minutes: ${copy.getMinutes()}, seconds: ${copy.getSeconds()}"
    )

  private def assertPGIntervalSeconds(original: PGInterval, seconds: Double): Unit =
    assertEqualsDouble(original.getSeconds(), seconds, 0.00000051,
      s"PGInterval(seconds= $seconds).getSeconds()")

  conn.test("onlineTests") { c =>
    TestUtil.createTable(c, "testinterval", "v interval")
    try
      val pstmt = c.prepareStatement("INSERT INTO testinterval VALUES (?)")
      pstmt.setObject(1, new PGInterval(2004, 13, 28, 0, 0, 43000.9013))
      pstmt.executeUpdate()
      pstmt.close()

      val stmt = c.createStatement()
      val rs = stmt.executeQuery("SELECT v FROM testinterval")
      assert(rs.next())
      val pgi = rs.getObject(1).asInstanceOf[PGInterval]
      assertEquals(pgi.getYears(), 2005)
      assertEquals(pgi.getMonths(), 1)
      assertEquals(pgi.getDays(), 28)
      assertEquals(pgi.getHours(), 11)
      assertEquals(pgi.getMinutes(), 56)
      assertEqualsDouble(pgi.getSeconds(), 40.9013, 0.000001)
      assert(!rs.next())
      rs.close()
      stmt.close()
    finally
      TestUtil.dropTable(c, "testinterval")
  }

  conn.test("stringToIntervalCoercion") { c =>
    TestUtil.createTable(c, "testdate", "v date")
    try
      val stmt = c.createStatement()
      stmt.executeUpdate(TestUtil.insertSQL("testdate", "'2010-01-01'"))
      stmt.executeUpdate(TestUtil.insertSQL("testdate", "'2010-01-02'"))
      stmt.executeUpdate(TestUtil.insertSQL("testdate", "'2010-01-04'"))
      stmt.executeUpdate(TestUtil.insertSQL("testdate", "'2010-01-05'"))
      stmt.close()

      val pstmt = c.prepareStatement(
        "SELECT v FROM testdate WHERE v < (?::timestamp with time zone + ? * ?::interval) ORDER BY v")
      pstmt.setObject(1, makeDate(2010, 1, 1))
      pstmt.setObject(2, 2: Integer)
      pstmt.setObject(3, "1 day")
      val rs = pstmt.executeQuery()

      assertNotEquals(rs, null)

      assert(rs.next())
      var d = rs.getDate(1)
      assertNotEquals(d, null)
      assertEquals(d, makeDate(2010, 1, 1))

      assert(rs.next())
      d = rs.getDate(1)
      assertNotEquals(d, null)
      assertEquals(d, makeDate(2010, 1, 2))

      assert(!rs.next())

      rs.close()
      pstmt.close()
    finally
      TestUtil.dropTable(c, "testdate")
  }

  test("intervalToStringCoercion") {
    val interval = new PGInterval("1 year 3 months")
    val coercedStringValue = interval.toString
    assertEquals(coercedStringValue, "1 years 3 mons")
  }

  test("checkCapitalization") {
    val pgi = new PGInterval("1 year 3 months 4 days 5 hours 6 minutes")
    val yCapital = new PGInterval("1 Year 3 months 4 days 5 hours 6 minutes")
    val mCapital = new PGInterval("1 year 3 Months 4 days 5 hours 6 minutes")
    val dCapital = new PGInterval("1 year 3 months 4 Days 5 hours 6 minutes")
    val hCapital = new PGInterval("1 year 3 months 4 days 5 Hours 6 minutes")
    val minCapital = new PGInterval("1 year 3 months 4 days 5 hours 6 Minutes")

    assertEquals(yCapital, pgi)
    assertEquals(mCapital, pgi)
    assertEquals(dCapital, pgi)
    assertEquals(hCapital, pgi)
    assertEquals(minCapital, pgi)
  }

  conn.test("daysHours") { c =>
    val stmt = c.createStatement()
    val rs = stmt.executeQuery("SELECT '101:12:00'::interval")
    assert(rs.next())
    val i = rs.getObject(1).asInstanceOf[PGInterval]
    // 8.1 servers store hours and days separately.
    assertEquals(i.getDays(), 0)
    assertEquals(i.getHours(), 101)
    assertEquals(i.getMinutes(), 12)
  }

  test("addRounding") {
    val pgi = new PGInterval(0, 0, 0, 0, 0, 0.6006)
    val cal = Calendar.getInstance()
    val origTime = cal.getTime.getTime
    pgi.add(cal)
    val newTime = cal.getTime.getTime
    assertEquals(newTime - origTime, 601L)
    pgi.setSeconds(-0.6006)
    pgi.add(cal)
    assertEquals(cal.getTime.getTime, origTime)
  }

  test("offlineTests") {
    var pgi = new PGInterval(2004, 4, 20, 15, 57, 12.1)

    assertEquals(pgi.getYears(), 2004)
    assertEquals(pgi.getMonths(), 4)
    assertEquals(pgi.getDays(), 20)
    assertEquals(pgi.getHours(), 15)
    assertEquals(pgi.getMinutes(), 57)
    assertEqualsDouble(pgi.getSeconds(), 12.1, 0.0)

    val pgi2 = new PGInterval("@ 2004 years 4 mons 20 days 15 hours 57 mins 12.1 secs")
    assertEquals(pgi2, pgi)

    // Singular units
    val pgi3 = new PGInterval("@ 2004 year 4 mon 20 day 15 hour 57 min 12.1 sec")
    assertEquals(pgi3, pgi)

    val pgi4 = new PGInterval("2004 years 4 mons 20 days 15:57:12.1")
    assertEquals(pgi4, pgi)

    // Ago test
    pgi = new PGInterval("@ 2004 years 4 mons 20 days 15 hours 57 mins 12.1 secs ago")
    assertEquals(pgi.getYears(), -2004)
    assertEquals(pgi.getMonths(), -4)
    assertEquals(pgi.getDays(), -20)
    assertEquals(pgi.getHours(), -15)
    assertEquals(pgi.getMinutes(), -57)
    assertEqualsDouble(pgi.getSeconds(), -12.1, 0.0)

    // Char test
    pgi = new PGInterval("@ +2004 years -4 mons +20 days -15 hours +57 mins -12.1 secs")
    assertEquals(pgi.getYears(), 2004)
    assertEquals(pgi.getMonths(), -4)
    assertEquals(pgi.getDays(), 20)
    assertEquals(pgi.getHours(), -15)
    assertEquals(pgi.getMinutes(), 57)
    assertEqualsDouble(pgi.getSeconds(), -12.1, 0.0)

    // Unjustified interval test
    pgi = new PGInterval("@ 0 years 0 mons 0 days 900 hours 0 mins 0.00 secs")
    assertEquals(pgi.getYears(), 0)
    assertEquals(pgi.getMonths(), 0)
    assertEquals(pgi.getDays(), 0)
    assertEquals(pgi.getHours(), 900)
    assertEquals(pgi.getMinutes(), 0)
    assertEqualsDouble(pgi.getSeconds(), 0.0, 0.0)
  }

  test("calendar") {
    var cal = getStartCalendar()

    var pgi = new PGInterval("@ 1 year 1 mon 1 day 1 hour 1 minute 1 secs")
    pgi.add(cal)

    assertEquals(cal.get(Calendar.YEAR), 2006)
    assertEquals(cal.get(Calendar.MONTH), 5)
    assertEquals(cal.get(Calendar.DAY_OF_MONTH), 30)
    assertEquals(cal.get(Calendar.HOUR_OF_DAY), 16)
    assertEquals(cal.get(Calendar.MINUTE), 36)
    assertEquals(cal.get(Calendar.SECOND), 43)
    assertEquals(cal.get(Calendar.MILLISECOND), 100)

    pgi = new PGInterval("@ 1 year 1 mon 1 day 1 hour 1 minute 1 secs ago")
    pgi.add(cal)

    assertEquals(cal.get(Calendar.YEAR), 2005)
    assertEquals(cal.get(Calendar.MONTH), 4)
    assertEquals(cal.get(Calendar.DAY_OF_MONTH), 29)
    assertEquals(cal.get(Calendar.HOUR_OF_DAY), 15)
    assertEquals(cal.get(Calendar.MINUTE), 35)
    assertEquals(cal.get(Calendar.SECOND), 42)
    assertEquals(cal.get(Calendar.MILLISECOND), 100)

    cal = getStartCalendar()

    pgi = new PGInterval("@ 1 year -23 hours -3 mins -3.30 secs")
    pgi.add(cal)

    assertEquals(cal.get(Calendar.YEAR), 2006)
    assertEquals(cal.get(Calendar.MONTH), 4)
    assertEquals(cal.get(Calendar.DAY_OF_MONTH), 28)
    assertEquals(cal.get(Calendar.HOUR_OF_DAY), 16)
    assertEquals(cal.get(Calendar.MINUTE), 32)
    assertEquals(cal.get(Calendar.SECOND), 38)
    assertEquals(cal.get(Calendar.MILLISECOND), 800)

    pgi = new PGInterval("@ 1 year -23 hours -3 mins -3.30 secs ago")
    pgi.add(cal)

    assertEquals(cal.get(Calendar.YEAR), 2005)
    assertEquals(cal.get(Calendar.MONTH), 4)
    assertEquals(cal.get(Calendar.DAY_OF_MONTH), 29)
    assertEquals(cal.get(Calendar.HOUR_OF_DAY), 15)
    assertEquals(cal.get(Calendar.MINUTE), 35)
    assertEquals(cal.get(Calendar.SECOND), 42)
    assertEquals(cal.get(Calendar.MILLISECOND), 100)
  }

  test("date") {
    val date = getStartCalendar().getTime
    val date2 = getStartCalendar().getTime

    val pgi = new PGInterval("@ +2004 years -4 mons +20 days -15 hours +57 mins -12.1 secs")
    pgi.add(date)

    val pgi2 = new PGInterval("@ +2004 years -4 mons +20 days -15 hours +57 mins -12.1 secs ago")
    pgi2.add(date)

    assertEquals(date, date2)
  }

  test("postgresDate") {
    val date = getStartCalendar().getTime
    val date2 = getStartCalendar().getTime

    val pgi = new PGInterval("+2004 years -4 mons +20 days -15:57:12.1")
    pgi.add(date)

    val pgi2 = new PGInterval("-2004 years 4 mons -20 days 15:57:12.1")
    pgi2.add(date)

    assertEquals(date, date2)
  }

  test("iSO8601") {
    var pgi = new PGInterval("P1Y2M3DT4H5M6S")
    assertEquals(pgi.getYears(), 1)
    assertEquals(pgi.getMonths(), 2)
    assertEquals(pgi.getDays(), 3)
    assertEquals(pgi.getHours(), 4)
    assertEquals(pgi.getMinutes(), 5)
    assertEqualsDouble(pgi.getSeconds(), 6.0, 0.1)

    pgi = new PGInterval("P-1Y2M3DT4H5M6S")
    assertEquals(pgi.getYears(), -1)

    pgi = new PGInterval("P1Y2M")
    assertEquals(pgi.getYears(), 1)
    assertEquals(pgi.getMonths(), 2)
    assertEquals(pgi.getDays(), 0)

    pgi = new PGInterval("P3DT4H5M6S")
    assertEquals(pgi.getYears(), 0)

    pgi = new PGInterval("P-1Y-2M3DT-4H-5M-6S")
    assertEquals(pgi.getYears(), -1)
    assertEquals(pgi.getMonths(), -2)
    assertEquals(pgi.getHours(), -4)

    pgi = new PGInterval("PT6.123456S")
    assertEqualsDouble(pgi.getSeconds(), 6.123456, 0.0)
    assertEquals(pgi.getWholeSeconds(), 6)
    assertEquals(pgi.getMicroSeconds(), 123456)

    pgi = new PGInterval("PT-6.123456S")
    assertEqualsDouble(pgi.getSeconds(), -6.123456, 0.0)
    assertEquals(pgi.getWholeSeconds(), -6)
    assertEquals(pgi.getMicroSeconds(), -123456)
  }

  conn.test("smallValue") { c =>
    TestUtil.createTable(c, "testinterval", "v interval")
    try
      val pstmt = c.prepareStatement("INSERT INTO testinterval VALUES (?)")
      pstmt.setObject(1, new PGInterval("0.0001 seconds"))
      pstmt.executeUpdate()
      pstmt.close()

      val stmt = c.createStatement()
      val rs = stmt.executeQuery("SELECT v FROM testinterval")
      assert(rs.next())
      val pgi = rs.getObject(1).asInstanceOf[PGInterval]
      assertEquals(pgi.getYears(), 0)
      assertEquals(pgi.getMonths(), 0)
      assertEquals(pgi.getDays(), 0)
      assertEquals(pgi.getHours(), 0)
      assertEquals(pgi.getMinutes(), 0)
      assertEquals(pgi.getWholeSeconds(), 0)
      assertEquals(pgi.getMicroSeconds(), 100)
      assert(!rs.next())
      rs.close()
      stmt.close()
    finally
      TestUtil.dropTable(c, "testinterval")
  }

  test("getValueForSmallValue") {
    val orig = new PGInterval("0.0001 seconds")
    val copy = new PGInterval(orig.getValue())
    assertEquals(copy, orig)
  }

  test("getValueForSmallValueWithCommaAsDecimalSeparatorInDefaultLocale") {
    val originalLocale = Locale.getDefault
    Locale.setDefault(Locale.GERMANY)
    try
      val orig = new PGInterval("0.0001 seconds")
      val copy = new PGInterval(orig.getValue())
      assertEquals(copy, orig)
    finally
      Locale.setDefault(originalLocale)
  }

  test("getSecondsForSmallValue") {
    val pgi = new PGInterval("0.000001 seconds")
    assertEqualsDouble(pgi.getSeconds(), 0.000001, 0.000000001)
  }

  test("randomIntervalsRoundtripTest") {
    val random = ThreadLocalRandom.current()
    for i <- 0 until 1000000 do
      val years = random.nextInt(-177000000, 177000000)
      val months = random.nextInt(-10000, 10000)
      val days = random.nextInt(-10000, 10000)
      val hours = random.nextInt(-10000, 10000)
      val minutes = random.nextInt(-10000, 10000)
      val seconds = random.nextDouble(-100000, 100000)
      try
        assertIntervalGetValue(years, months, days, hours, minutes, seconds)
      catch
        case e: AssertionError => throw e
        case t: Throwable =>
          throw new AssertionError(
            s"Failed to test interval $years years $months months $days days " +
              s"$hours hours $minutes minutes $seconds seconds",
            t)
  }

  for seconds <- List(1.9999998, 1.9999997, 1.9999996, 1.9999995, 1.9999994) do
    test(s"edgeCaseSecondsTest($seconds)") {
      assertIntervalGetValue(0, 0, 0, 0, 0, seconds)
      assertIntervalGetValue(0, 0, 0, 0, 0, -seconds)
    }

  test("secondEdgeCasesTest") {
    for
      prefix <- 0 until 6
      suffix <- 0 until (6 - prefix)
      wholeSeconds <- 0 until 2
      sign <- List(-1, 1)
    do
      val microsPart = "123456".substring(0, 6 - prefix - suffix)
      val micros = Integer.parseInt(microsPart + "000000".substring(0, suffix))
      val seconds = (wholeSeconds + micros / 1_000_000.0) * sign
      val interval = new PGInterval(0, 0, 0, 0, 0, seconds)
      assertPGIntervalSeconds(interval, seconds)
      val result = interval.getValue()

      val expectedValue =
        (if sign == -1 then "-" else "") + wholeSeconds + "." + "000000".substring(0, prefix) + microsPart + " secs"
      assertEquals(result, expectedValue, s"Input seconds: $seconds")
  }

  test("microSecondsAreRoundedToNearest") {
    val pgi = new PGInterval("0.0000007 seconds")
    assertEquals(pgi.getMicroSeconds(), 1)
  }
