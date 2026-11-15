/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

import java.time.{DayOfWeek, Instant, LocalDate, LocalDateTime, ZoneId, ZoneOffset, ZonedDateTime}
import java.time.temporal.{ChronoField, WeekFields}
import java.util.{Calendar, Date, GregorianCalendar, Locale, TimeZone}

/** The `java.util.Calendar`/`GregorianCalendar` shims (scala-native-jdbc core module).
  *
  * Every expectation is a JDK value. Where possible it is derived from java.time (proleptic Gregorian, the
  * same as GregorianCalendar from 1582-10-15 on); Julian dates before the cutover are computed by hand in
  * the comments. The suite only uses the public JDK API, so it runs unchanged on the JVM against the real
  * JDK classes.
  */
class CalendarShimTest extends munit.FunSuite {

  private val UTC = TimeZone.getTimeZone("UTC")
  private val Warsaw = TimeZone.getTimeZone("Europe/Warsaw")
  private val NewYork = TimeZone.getTimeZone("America/New_York")
  private val HOUR = 3600000
  private val DAY = 86400000L

  private def cal(zone: TimeZone, locale: Locale = Locale.US): GregorianCalendar = {
    val c = new GregorianCalendar(zone, locale)
    c.clear()
    c
  }

  private def millis(ldt: LocalDateTime, zone: String): Long =
    ZonedDateTime.of(ldt, ZoneId.of(zone)).toInstant().toEpochMilli()

  private def utcMillis(date: LocalDate): Long = date.toEpochDay() * DAY

  // ------------------------------------------------------------------ constants and factories

  test("field and value constants") {
    assertEquals(Calendar.ERA, 0)
    assertEquals(Calendar.DAY_OF_MONTH, Calendar.DATE)
    assertEquals(Calendar.DST_OFFSET, 16)
    assertEquals(Calendar.FIELD_COUNT, 17)
    assertEquals(Calendar.SUNDAY, 1)
    assertEquals(Calendar.SATURDAY, 7)
    assertEquals(Calendar.JANUARY, 0)
    assertEquals(Calendar.DECEMBER, 11)
    assertEquals(Calendar.PM, 1)
    assertEquals(GregorianCalendar.BC, 0)
    assertEquals(GregorianCalendar.AD, 1)
  }

  test("getInstance returns a GregorianCalendar set to now") {
    val before = System.currentTimeMillis()
    val all = Seq(
      Calendar.getInstance(),
      Calendar.getInstance(Warsaw),
      Calendar.getInstance(Locale.US),
      Calendar.getInstance(NewYork, Locale.UK)
    )
    val after = System.currentTimeMillis()
    for (c <- all) {
      assert(c.isInstanceOf[GregorianCalendar], c.getClass().getName())
      assert(c.getTimeInMillis() >= before && c.getTimeInMillis() <= after)
      assert(c.isLenient())
    }
    assertEquals(all(1).getTimeZone().getID(), "Europe/Warsaw")
    assertEquals(all(3).getTimeZone().getID(), "America/New_York")
  }

  test("week data follows the locale") {
    val us = Calendar.getInstance(UTC, Locale.US)
    assertEquals(us.getFirstDayOfWeek(), Calendar.SUNDAY)
    assertEquals(us.getMinimalDaysInFirstWeek(), 1)
    val pl = Calendar.getInstance(UTC, new Locale("pl", "PL"))
    assertEquals(pl.getFirstDayOfWeek(), Calendar.MONDAY)
    assertEquals(pl.getMinimalDaysInFirstWeek(), 4)
    // not Locale.UK: scala-java-locales resolves it to Locale.ROOT unless en-GB is in its locale db
    val uk = new GregorianCalendar(new Locale("en", "GB"))
    assertEquals(uk.getFirstDayOfWeek(), Calendar.MONDAY)
    assertEquals(uk.getMinimalDaysInFirstWeek(), 4)
  }

  test("field constructors compute the time lazily in the default zone") {
    val c = new GregorianCalendar(2024, Calendar.MARCH, 15, 13, 45, 30)
    assertEquals(c.get(Calendar.YEAR), 2024)
    assertEquals(c.get(Calendar.MONTH), Calendar.MARCH)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 15)
    assertEquals(c.get(Calendar.HOUR_OF_DAY), 13)
    assertEquals(c.get(Calendar.HOUR), 1)
    assertEquals(c.get(Calendar.AM_PM), Calendar.PM)
    assertEquals(c.get(Calendar.SECOND), 30)
    assertEquals(c.get(Calendar.MILLISECOND), 0)
    val zone = TimeZone.getDefault().toZoneId()
    assertEquals(c.getTimeInMillis(), millis(LocalDateTime.of(2024, 3, 15, 13, 45, 30), zone.getId()))
    val d = new GregorianCalendar(2024, Calendar.JANUARY, 2)
    assertEquals(d.get(Calendar.HOUR_OF_DAY), 0)
    assertEquals(d.get(Calendar.DAY_OF_WEEK), Calendar.TUESDAY)
    val e = new GregorianCalendar(2024, Calendar.JANUARY, 2, 23, 59)
    assertEquals(e.get(Calendar.MINUTE), 59)
    assertEquals(e.get(Calendar.SECOND), 0)
  }

  // ------------------------------------------------------------------ time zones and DST

  test("instant to fields: Europe/Warsaw standard and daylight time") {
    val c = cal(Warsaw)
    val winter = Instant.parse("2024-01-15T10:00:00Z")
    c.setTimeInMillis(winter.toEpochMilli())
    assertEquals(c.get(Calendar.HOUR_OF_DAY), ZonedDateTime.ofInstant(winter, ZoneId.of("Europe/Warsaw")).getHour())
    assertEquals(c.get(Calendar.ZONE_OFFSET), HOUR)
    assertEquals(c.get(Calendar.DST_OFFSET), 0)

    val summer = Instant.parse("2024-07-15T10:00:00Z")
    c.setTimeInMillis(summer.toEpochMilli())
    assertEquals(c.get(Calendar.HOUR_OF_DAY), 12)
    assertEquals(c.get(Calendar.ZONE_OFFSET), HOUR)
    assertEquals(c.get(Calendar.DST_OFFSET), HOUR)
    assertEquals(c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET), Warsaw.getOffset(summer.toEpochMilli()))
  }

  test("instant to fields: America/New_York standard and daylight time") {
    val c = cal(NewYork)
    c.setTimeInMillis(Instant.parse("2024-01-15T10:00:00Z").toEpochMilli())
    assertEquals(c.get(Calendar.HOUR_OF_DAY), 5)
    assertEquals(c.get(Calendar.ZONE_OFFSET), -5 * HOUR)
    assertEquals(c.get(Calendar.DST_OFFSET), 0)
    c.setTimeInMillis(Instant.parse("2024-07-15T10:00:00Z").toEpochMilli())
    assertEquals(c.get(Calendar.HOUR_OF_DAY), 6)
    assertEquals(c.get(Calendar.ZONE_OFFSET), -5 * HOUR)
    assertEquals(c.get(Calendar.DST_OFFSET), HOUR)
  }

  test("fields to instant: ordinary local times use the zone's offset at that time") {
    for ((zone, ldt) <- Seq(
        "Europe/Warsaw" -> LocalDateTime.of(2024, 1, 15, 11, 0),
        "Europe/Warsaw" -> LocalDateTime.of(2024, 7, 15, 12, 0),
        "America/New_York" -> LocalDateTime.of(2024, 1, 15, 5, 30),
        "America/New_York" -> LocalDateTime.of(2024, 7, 15, 6, 30)
      )) {
      val c = cal(TimeZone.getTimeZone(zone))
      c.set(ldt.getYear(), ldt.getMonthValue() - 1, ldt.getDayOfMonth(), ldt.getHour(), ldt.getMinute(), 0)
      assertEquals(c.getTimeInMillis(), millis(ldt, zone), s"$zone $ldt")
    }
  }

  test("fields to instant: a local time in a DST gap is read with the offset before the gap") {
    // 2024-03-31 02:30 does not exist in Warsaw; like java.time, the JDK moves it forward by the gap length
    val w = cal(Warsaw)
    w.set(2024, Calendar.MARCH, 31, 2, 30)
    assertEquals(w.getTimeInMillis(), Instant.parse("2024-03-31T01:30:00Z").toEpochMilli())
    assertEquals(w.getTimeInMillis(), millis(LocalDateTime.of(2024, 3, 31, 2, 30), "Europe/Warsaw"))
    assertEquals(w.get(Calendar.HOUR_OF_DAY), 3)
    assertEquals(w.get(Calendar.DST_OFFSET), HOUR)

    // 2024-03-10 02:30 does not exist in New York
    val ny = cal(NewYork)
    ny.set(2024, Calendar.MARCH, 10, 2, 30)
    assertEquals(ny.getTimeInMillis(), Instant.parse("2024-03-10T07:30:00Z").toEpochMilli())
    assertEquals(ny.get(Calendar.HOUR_OF_DAY), 3)
  }

  test("fields to instant: a local time in a DST overlap is read as standard time") {
    // 2024-10-27 02:30 happens twice in Warsaw; the JDK takes the later (standard time, +01:00) instant,
    // which is java.time's withLaterOffsetAtOverlap
    val w = cal(Warsaw)
    w.set(2024, Calendar.OCTOBER, 27, 2, 30)
    val later = ZonedDateTime.of(LocalDateTime.of(2024, 10, 27, 2, 30), ZoneId.of("Europe/Warsaw")).withLaterOffsetAtOverlap()
    assertEquals(w.getTimeInMillis(), later.toInstant().toEpochMilli())
    assertEquals(w.getTimeInMillis(), Instant.parse("2024-10-27T01:30:00Z").toEpochMilli())
    assertEquals(w.get(Calendar.DST_OFFSET), 0)

    // 2024-11-03 01:30 happens twice in New York
    val ny = cal(NewYork)
    ny.set(2024, Calendar.NOVEMBER, 3, 1, 30)
    assertEquals(ny.getTimeInMillis(), Instant.parse("2024-11-03T06:30:00Z").toEpochMilli())
    assertEquals(ny.get(Calendar.ZONE_OFFSET), -5 * HOUR)
    assertEquals(ny.get(Calendar.DST_OFFSET), 0)
  }

  test("explicit ZONE_OFFSET and DST_OFFSET fields override the zone") {
    val c = cal(Warsaw)
    c.set(2024, Calendar.JULY, 15, 12, 0)
    c.set(Calendar.ZONE_OFFSET, 0)
    c.set(Calendar.DST_OFFSET, 0)
    assertEquals(c.getTimeInMillis(), Instant.parse("2024-07-15T12:00:00Z").toEpochMilli())
    val d = cal(Warsaw)
    d.set(2024, Calendar.JANUARY, 15, 12, 0)
    d.set(Calendar.ZONE_OFFSET, 3 * HOUR)
    assertEquals(d.getTimeInMillis(), Instant.parse("2024-01-15T09:00:00Z").toEpochMilli())
  }

  test("a fixed-offset custom zone") {
    val c = cal(TimeZone.getTimeZone("GMT+05:30"))
    c.set(2024, Calendar.JUNE, 1, 0, 0, 0)
    assertEquals(c.getTimeInMillis(), Instant.parse("2024-05-31T18:30:00Z").toEpochMilli())
    assertEquals(c.get(Calendar.ZONE_OFFSET), 5 * HOUR + 30 * 60000)
    assertEquals(c.get(Calendar.DST_OFFSET), 0)
  }

  test("setTimeZone keeps the instant and recomputes the fields from it") {
    val c = cal(UTC)
    val t = Instant.parse("2024-07-15T22:30:00Z").toEpochMilli()
    c.setTimeInMillis(t)
    assertEquals(c.get(Calendar.HOUR_OF_DAY), 22)
    c.setTimeZone(Warsaw)
    assertEquals(c.getTimeInMillis(), t)
    assertEquals(c.get(Calendar.HOUR_OF_DAY), 0)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 16)
    assertEquals(c.get(Calendar.DST_OFFSET), HOUR)
    assertEquals(c.getTimeZone().getID(), "Europe/Warsaw")
  }

  test("setTimeZone before the time is computed reads the set fields in the new zone") {
    val c = cal(UTC)
    c.set(2024, Calendar.JULY, 15, 12, 0, 0)
    c.setTimeZone(NewYork)
    assertEquals(c.getTimeInMillis(), Instant.parse("2024-07-15T16:00:00Z").toEpochMilli())
  }

  // ------------------------------------------------------------------ eras

  test("BC dates use the Julian calendar") {
    // Julian 1 BC (year 0) Jan 1: Julian 1 AD Jan 1 is proleptic Gregorian 0000-12-30 (ISO year 0 = 1 BC),
    // and the Julian year 1 BC is a leap year (366 days), so Julian 1 BC Jan 1 = 0000-12-30 - 366 days
    // = ISO -0001-12-30
    val expected = utcMillis(LocalDate.of(-1, 12, 30))
    val c = cal(UTC)
    c.set(Calendar.ERA, GregorianCalendar.BC)
    c.set(1, Calendar.JANUARY, 1)
    assertEquals(c.getTimeInMillis(), expected)
    assertEquals(c.get(Calendar.ERA), GregorianCalendar.BC)
    assertEquals(c.get(Calendar.YEAR), 1)

    val back = cal(UTC)
    back.setTimeInMillis(expected)
    assertEquals(back.get(Calendar.ERA), GregorianCalendar.BC)
    assertEquals(back.get(Calendar.YEAR), 1)
    assertEquals(back.get(Calendar.MONTH), Calendar.JANUARY)
    assertEquals(back.get(Calendar.DAY_OF_MONTH), 1)

    // one day earlier is Julian 2 BC Dec 31
    back.setTimeInMillis(expected - DAY)
    assertEquals(back.get(Calendar.ERA), GregorianCalendar.BC)
    assertEquals(back.get(Calendar.YEAR), 2)
    assertEquals(back.get(Calendar.MONTH), Calendar.DECEMBER)
    assertEquals(back.get(Calendar.DAY_OF_MONTH), 31)
  }

  test("lenient year 0 is 1 BC and negative years count back through BC") {
    val c = cal(UTC)
    c.set(0, Calendar.JANUARY, 1)
    assertEquals(c.getTimeInMillis(), utcMillis(LocalDate.of(-1, 12, 30)))
    assertEquals(c.get(Calendar.ERA), GregorianCalendar.BC)
    assertEquals(c.get(Calendar.YEAR), 1)

    val d = cal(UTC)
    d.set(-1, Calendar.JANUARY, 1)
    assertEquals(d.get(Calendar.ERA), GregorianCalendar.BC)
    assertEquals(d.get(Calendar.YEAR), 2)

    // AD 1 Jan 1 minus one year is 1 BC Jan 1; plus one year from 1 BC is AD 1
    val e = cal(UTC)
    e.set(1, Calendar.JANUARY, 1)
    e.add(Calendar.YEAR, -1)
    assertEquals(e.get(Calendar.ERA), GregorianCalendar.BC)
    assertEquals(e.get(Calendar.YEAR), 1)
    e.add(Calendar.YEAR, 1)
    assertEquals(e.get(Calendar.ERA), GregorianCalendar.AD)
    assertEquals(e.get(Calendar.YEAR), 1)
    assertEquals(e.getTimeInMillis(), utcMillis(LocalDate.of(0, 12, 30)))
  }

  test("an invalid ERA is rejected") {
    val c = cal(UTC)
    c.set(Calendar.ERA, 2)
    intercept[IllegalArgumentException](c.getTimeInMillis())
  }

  // ------------------------------------------------------------------ Julian-Gregorian cutover

  test("the default Gregorian cutover is 1582-10-15") {
    val c = new GregorianCalendar(UTC)
    assertEquals(c.getGregorianChange().getTime(), -12219292800000L)
    assertEquals(c.getGregorianChange().getTime(), utcMillis(LocalDate.of(1582, 10, 15)))
  }

  test("1582-10-04 (Julian) is followed by 1582-10-15 (Gregorian)") {
    val c = cal(UTC)
    c.set(1582, Calendar.OCTOBER, 4)
    // the day before the cutover instant
    assertEquals(c.getTimeInMillis(), -12219292800000L - DAY)
    c.add(Calendar.DAY_OF_MONTH, 1)
    assertEquals(c.get(Calendar.YEAR), 1582)
    assertEquals(c.get(Calendar.MONTH), Calendar.OCTOBER)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 15)
    assertEquals(c.getTimeInMillis(), -12219292800000L)
    // 1582-10-04 was a Thursday, 1582-10-15 a Friday
    assertEquals(c.get(Calendar.DAY_OF_WEEK), Calendar.FRIDAY)
    c.add(Calendar.DAY_OF_MONTH, -1)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 4)
    assertEquals(c.get(Calendar.DAY_OF_WEEK), Calendar.THURSDAY)
  }

  test("dates skipped by the cutover: lenient reads them as Julian, strict rejects them") {
    // lenient 1582-10-10 is Julian Oct 10 = Gregorian Oct 20
    val c = cal(UTC)
    c.set(1582, Calendar.OCTOBER, 10)
    assertEquals(c.getTimeInMillis(), utcMillis(LocalDate.of(1582, 10, 20)))
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 20)
    val strict = cal(UTC)
    strict.setLenient(false)
    strict.set(1582, Calendar.OCTOBER, 10)
    intercept[IllegalArgumentException](strict.getTimeInMillis())
  }

  test("the cutover year has 355 days") {
    val c = cal(UTC)
    c.set(1582, Calendar.JUNE, 1)
    assertEquals(c.getActualMaximum(Calendar.DAY_OF_YEAR), 355)
    c.set(1582, Calendar.DECEMBER, 31)
    assertEquals(c.get(Calendar.DAY_OF_YEAR), 355)
    c.set(1582, Calendar.OCTOBER, 1)
    assertEquals(c.getActualMaximum(Calendar.DAY_OF_MONTH), 31)
  }

  test("dates before the cutover are Julian") {
    // Julian 1000-01-01: Julian and Gregorian dates differ by 5 days between 900-03-01 and 1000-02-28
    // (centuries 900 and 1000 are Julian leap years only), so it is Gregorian 1000-01-06
    val c = cal(UTC)
    c.set(1000, Calendar.JANUARY, 1)
    assertEquals(c.getTimeInMillis(), utcMillis(LocalDate.of(1000, 1, 6)))
    // Julian 1500-03-01: the difference is 10 days after 1500-02-29 (Julian only)
    c.set(1500, Calendar.MARCH, 1)
    assertEquals(c.getTimeInMillis(), utcMillis(LocalDate.of(1500, 3, 11)))
    c.setTimeInMillis(utcMillis(LocalDate.of(1500, 3, 10)))
    assertEquals(c.get(Calendar.MONTH), Calendar.FEBRUARY)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 29)
  }

  test("isLeapYear: Julian rule before the cutover, Gregorian after") {
    val c = new GregorianCalendar(UTC)
    assert(c.isLeapYear(1500)) // Julian: every 4th year
    assert(c.isLeapYear(1300))
    assert(!c.isLeapYear(1582))
    assert(c.isLeapYear(1600))
    assert(!c.isLeapYear(1700)) // Gregorian: centuries only if divisible by 400
    assert(!c.isLeapYear(1900))
    assert(c.isLeapYear(2000))
    assert(c.isLeapYear(2024))
    assert(c.isLeapYear(0)) // 1 BC

    val feb1500 = cal(UTC)
    feb1500.set(1500, Calendar.FEBRUARY, 1)
    assertEquals(feb1500.getActualMaximum(Calendar.DAY_OF_MONTH), 29)
    feb1500.set(1700, Calendar.FEBRUARY, 1)
    assertEquals(feb1500.getActualMaximum(Calendar.DAY_OF_MONTH), 28)
  }

  test("setGregorianChange: a pure Gregorian calendar") {
    val c = cal(UTC)
    c.setGregorianChange(new Date(Long.MinValue))
    c.set(1000, Calendar.JANUARY, 1)
    assertEquals(c.getTimeInMillis(), utcMillis(LocalDate.of(1000, 1, 1)))
    assert(!c.isLeapYear(1500))
    c.set(0, Calendar.JANUARY, 1)
    assertEquals(c.getTimeInMillis(), utcMillis(LocalDate.of(0, 1, 1)))
  }

  // ------------------------------------------------------------------ computed fields

  test("day of week, day of year and week fields agree with java.time week rules") {
    for ((locale, first, minDays) <- Seq((Locale.US, DayOfWeek.SUNDAY, 1), (new Locale("pl", "PL"), DayOfWeek.MONDAY, 4))) {
      val weeks = WeekFields.of(first, minDays)
      val c = cal(UTC, locale)
      var date = LocalDate.of(2023, 12, 1)
      while (date.isBefore(LocalDate.of(2026, 2, 1))) {
        c.setTimeInMillis(utcMillis(date) + 12 * HOUR)
        val msg = s"$date $locale"
        assertEquals(c.get(Calendar.DAY_OF_WEEK), date.getDayOfWeek().getValue() % 7 + 1, msg)
        assertEquals(c.get(Calendar.DAY_OF_YEAR), date.getDayOfYear(), msg)
        assertEquals(c.get(Calendar.WEEK_OF_YEAR), date.get(weeks.weekOfWeekBasedYear()), msg)
        assertEquals(c.get(Calendar.WEEK_OF_MONTH), date.get(weeks.weekOfMonth()), msg)
        assertEquals(c.get(Calendar.DAY_OF_WEEK_IN_MONTH), (date.getDayOfMonth() - 1) / 7 + 1, msg)
        date = date.plusDays(1)
      }
    }
  }

  test("AM_PM and HOUR") {
    val c = cal(UTC)
    for ((hourOfDay, ampm, hour) <- Seq((0, Calendar.AM, 0), (11, Calendar.AM, 11), (12, Calendar.PM, 0), (23, Calendar.PM, 11))) {
      c.setTimeInMillis(hourOfDay * HOUR.toLong + 30 * 60000)
      assertEquals(c.get(Calendar.AM_PM), ampm)
      assertEquals(c.get(Calendar.HOUR), hour)
      assertEquals(c.get(Calendar.HOUR_OF_DAY), hourOfDay)
    }
  }

  test("field resolution: the most recently set fields win") {
    val c = cal(UTC)
    c.set(2024, Calendar.MARCH, 15)
    c.set(Calendar.DAY_OF_YEAR, 1)
    assertEquals(c.get(Calendar.MONTH), Calendar.JANUARY)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 1)
    c.set(Calendar.DAY_OF_YEAR, 100)
    c.set(Calendar.DAY_OF_MONTH, 20)
    // DAY_OF_MONTH is newer than DAY_OF_YEAR: it combines with the MONTH computed earlier (January)
    assertEquals(c.get(Calendar.MONTH), Calendar.JANUARY)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 20)
    c.set(Calendar.DAY_OF_YEAR, 100)
    assertEquals(c.get(Calendar.MONTH), Calendar.APRIL)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 9)

    c.set(Calendar.HOUR_OF_DAY, 9)
    c.set(Calendar.HOUR, 3)
    c.set(Calendar.AM_PM, Calendar.PM)
    assertEquals(c.get(Calendar.HOUR_OF_DAY), 15)
    c.set(Calendar.HOUR_OF_DAY, 7)
    assertEquals(c.get(Calendar.AM_PM), Calendar.AM)
    assertEquals(c.get(Calendar.HOUR), 7)

    // WEEK_OF_YEAR + DAY_OF_WEEK
    val w = cal(UTC, Locale.US)
    w.set(Calendar.YEAR, 2024)
    w.set(Calendar.WEEK_OF_YEAR, 10)
    w.set(Calendar.DAY_OF_WEEK, Calendar.WEDNESDAY)
    val expected = LocalDate.of(2024, 1, 1).`with`(WeekFields.of(DayOfWeek.SUNDAY, 1).weekOfWeekBasedYear(), 10)
      .`with`(WeekFields.of(DayOfWeek.SUNDAY, 1).dayOfWeek(), 4)
    assertEquals(w.getTimeInMillis(), utcMillis(expected))
  }

  test("lenient fields overflow into the next units") {
    val c = cal(UTC)
    c.set(2024, Calendar.JANUARY, 32, 25, 61, 61)
    assertEquals(c.getTimeInMillis(), Instant.parse("2024-02-02T02:02:01Z").toEpochMilli())
    c.set(2024, 13, 1)
    assertEquals(c.get(Calendar.YEAR), 2025)
    assertEquals(c.get(Calendar.MONTH), Calendar.FEBRUARY)
    c.set(2024, -1, 1)
    assertEquals(c.get(Calendar.YEAR), 2023)
    assertEquals(c.get(Calendar.MONTH), Calendar.DECEMBER)
  }

  test("clear and isSet") {
    val c = new GregorianCalendar(UTC)
    assert(c.isSet(Calendar.YEAR))
    c.clear(Calendar.YEAR)
    assert(!c.isSet(Calendar.YEAR))
    c.clear()
    for (f <- 0 until Calendar.FIELD_COUNT) assert(!c.isSet(f), f.toString)
    // a cleared calendar is 1970-01-01T00:00 in its zone
    assertEquals(c.getTimeInMillis(), 0L)
    assertEquals(c.get(Calendar.YEAR), 1970)
  }

  // ------------------------------------------------------------------ arithmetic

  test("add across month and year ends") {
    val c = cal(UTC)
    c.set(2024, Calendar.JANUARY, 31)
    c.add(Calendar.MONTH, 1)
    assertEquals(c.get(Calendar.MONTH), Calendar.FEBRUARY)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 29) // pinned to the month end
    c.add(Calendar.MONTH, 12)
    assertEquals(c.get(Calendar.YEAR), 2025)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 28)
    c.add(Calendar.MONTH, -14)
    assertEquals(c.get(Calendar.YEAR), 2023)
    assertEquals(c.get(Calendar.MONTH), Calendar.DECEMBER)

    c.set(2023, Calendar.DECEMBER, 31, 23, 59, 59)
    c.add(Calendar.SECOND, 1)
    assertEquals(c.getTimeInMillis(), Instant.parse("2024-01-01T00:00:00Z").toEpochMilli())
    c.add(Calendar.DAY_OF_MONTH, -1)
    assertEquals(c.get(Calendar.YEAR), 2023)
    assertEquals(c.get(Calendar.DAY_OF_YEAR), 365)
    c.add(Calendar.YEAR, 1)
    c.set(Calendar.MONTH, Calendar.FEBRUARY)
    c.set(Calendar.DAY_OF_MONTH, 29)
    c.add(Calendar.YEAR, 1)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 28) // 2025-02-28
    c.add(Calendar.WEEK_OF_YEAR, 1)
    assertEquals(c.getTimeInMillis(), utcMillis(LocalDate.of(2025, 3, 7)))
    c.add(Calendar.MILLISECOND, -1)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 6)
    assertEquals(c.get(Calendar.MILLISECOND), 999)
  }

  test("add across DST: date fields keep the wall time, time fields add elapsed time") {
    val c = cal(Warsaw)
    c.set(2024, Calendar.MARCH, 30, 12, 0, 0)
    val before = c.getTimeInMillis()
    c.add(Calendar.DAY_OF_MONTH, 1)
    assertEquals(c.get(Calendar.HOUR_OF_DAY), 12)
    assertEquals(c.getTimeInMillis() - before, 23 * HOUR.toLong)

    c.set(2024, Calendar.MARCH, 31, 1, 0, 0)
    c.add(Calendar.HOUR_OF_DAY, 1)
    assertEquals(c.get(Calendar.HOUR_OF_DAY), 3)
  }

  test("add rejects ZONE_OFFSET and DST_OFFSET") {
    val c = new GregorianCalendar(UTC)
    intercept[IllegalArgumentException](c.add(Calendar.ZONE_OFFSET, 1))
    intercept[IllegalArgumentException](c.add(Calendar.DST_OFFSET, 1))
  }

  test("roll changes one field without carrying") {
    val c = cal(UTC)
    c.set(2024, Calendar.JANUARY, 31, 23, 0, 0)
    c.roll(Calendar.HOUR_OF_DAY, true)
    assertEquals(c.get(Calendar.HOUR_OF_DAY), 0)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 31)
    c.roll(Calendar.MONTH, 1)
    assertEquals(c.get(Calendar.MONTH), Calendar.FEBRUARY)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 29)
    assertEquals(c.get(Calendar.YEAR), 2024)
    c.roll(Calendar.DAY_OF_MONTH, 1)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 1)
    assertEquals(c.get(Calendar.MONTH), Calendar.FEBRUARY)
    c.roll(Calendar.MONTH, false)
    assertEquals(c.get(Calendar.MONTH), Calendar.JANUARY)
    c.roll(Calendar.MINUTE, -1)
    assertEquals(c.get(Calendar.MINUTE), 59)
    assertEquals(c.get(Calendar.HOUR_OF_DAY), 0)
  }

  // ------------------------------------------------------------------ leniency

  test("non-lenient calendars reject out-of-range fields") {
    def strict(): GregorianCalendar = {
      val c = cal(UTC)
      c.setLenient(false)
      c
    }
    val month = strict()
    month.set(2024, 12, 1)
    assertEquals(intercept[IllegalArgumentException](month.getTimeInMillis()).getMessage(), "MONTH")

    val feb30 = strict()
    feb30.set(2024, Calendar.FEBRUARY, 30)
    assertEquals(intercept[IllegalArgumentException](feb30.getTimeInMillis()).getMessage(), "MONTH: 1 -> 2")
    // the fields are restored as they were set: leniently they normalize to March 1
    feb30.setLenient(true)
    assertEquals(feb30.get(Calendar.MONTH), Calendar.MARCH)

    val hour = strict()
    hour.set(Calendar.HOUR_OF_DAY, 24)
    assertEquals(intercept[IllegalArgumentException](hour.get(Calendar.YEAR)).getMessage(), "HOUR_OF_DAY")

    val leap = strict()
    leap.set(1700, Calendar.FEBRUARY, 29)
    intercept[IllegalArgumentException](leap.getTimeInMillis())
    val julianLeap = strict()
    julianLeap.set(1500, Calendar.FEBRUARY, 29)
    julianLeap.getTimeInMillis()

    val gap = cal(Warsaw)
    gap.setLenient(false)
    gap.set(2024, Calendar.MARCH, 31, 2, 30)
    assertEquals(intercept[IllegalArgumentException](gap.getTimeInMillis()).getMessage(), "HOUR_OF_DAY: 2 -> 3")

    val ok = strict()
    ok.set(2024, Calendar.FEBRUARY, 29, 23, 59, 59)
    assertEquals(ok.getTimeInMillis(), Instant.parse("2024-02-29T23:59:59Z").toEpochMilli())
    assert(!ok.isLenient())
  }

  // ------------------------------------------------------------------ limits

  test("minimum and maximum values") {
    val c = new GregorianCalendar(UTC)
    assertEquals(c.getMinimum(Calendar.DAY_OF_MONTH), 1)
    assertEquals(c.getMaximum(Calendar.DAY_OF_MONTH), 31)
    assertEquals(c.getLeastMaximum(Calendar.DAY_OF_MONTH), 28)
    assertEquals(c.getGreatestMinimum(Calendar.DAY_OF_MONTH), 1)
    assertEquals(c.getMaximum(Calendar.HOUR_OF_DAY), 23)
    assertEquals(c.getMaximum(Calendar.WEEK_OF_YEAR), 53)
    assertEquals(c.getMinimum(Calendar.ZONE_OFFSET), -13 * HOUR)
    assertEquals(c.getMaximum(Calendar.ERA), GregorianCalendar.AD)

    val d = cal(UTC)
    d.set(2023, Calendar.FEBRUARY, 10)
    assertEquals(d.getActualMaximum(Calendar.DAY_OF_MONTH), 28)
    assertEquals(d.getActualMinimum(Calendar.DAY_OF_MONTH), 1)
    assertEquals(d.getActualMaximum(Calendar.DAY_OF_YEAR), 365)
    d.set(2024, Calendar.FEBRUARY, 10)
    assertEquals(d.getActualMaximum(Calendar.DAY_OF_MONTH), 29)
    assertEquals(d.getActualMaximum(Calendar.DAY_OF_YEAR), 366)
    assertEquals(d.getActualMaximum(Calendar.HOUR_OF_DAY), 23)
    // ISO weeks: 2020 has 53 weeks, 2021 has 52
    val iso = cal(UTC, new Locale("pl", "PL"))
    iso.set(2020, Calendar.JUNE, 1)
    assertEquals(iso.getActualMaximum(Calendar.WEEK_OF_YEAR), 53)
    iso.set(2021, Calendar.JUNE, 1)
    assertEquals(iso.getActualMaximum(Calendar.WEEK_OF_YEAR), 52)
  }

  // ------------------------------------------------------------------ identity

  test("clone is deep and equal; equals/hashCode compare time and parameters") {
    val c = cal(Warsaw)
    c.set(2024, Calendar.MAY, 5, 10, 0)
    val copy = c.clone().asInstanceOf[GregorianCalendar]
    assertEquals(copy, c)
    assertEquals(copy.hashCode(), c.hashCode())
    assert(copy.getTimeZone() ne c.getTimeZone())
    assertEquals(copy.getTimeZone(), c.getTimeZone())

    copy.add(Calendar.DAY_OF_MONTH, 1)
    assertEquals(c.get(Calendar.DAY_OF_MONTH), 5)
    assertNotEquals(copy, c)
    assert(c.before(copy))
    assert(copy.after(c))
    assert(c.compareTo(copy) < 0)
    assert(copy.compareTo(c) > 0)
    assert(!c.before("not a calendar"))

    val other = c.clone().asInstanceOf[GregorianCalendar]
    assertEquals(other.compareTo(c), 0)
    other.setLenient(false)
    assertNotEquals(other, c)
    val zoned = c.clone().asInstanceOf[GregorianCalendar]
    zoned.setTimeZone(NewYork)
    assertNotEquals(zoned, c)
    val gregorianOnly = c.clone().asInstanceOf[GregorianCalendar]
    gregorianOnly.setGregorianChange(new Date(Long.MinValue))
    assertNotEquals(gregorianOnly, c)
  }

  test("toString") {
    val c = cal(UTC)
    c.set(Calendar.YEAR, 2024)
    val s = c.toString()
    assert(s.startsWith("java.util.GregorianCalendar[time=?,areFieldsSet=false,"), s)
    assert(s.contains(",YEAR=2024,MONTH=?,"), s)
    assert(s.endsWith(",DST_OFFSET=?]"), s)
  }

  // ------------------------------------------------------------------ java.time interop

  test("toInstant, getTime/setTime, toZonedDateTime and from") {
    val instant = Instant.parse("2024-07-15T10:15:30.123Z")
    val c = cal(Warsaw)
    c.setTime(Date.from(instant))
    assertEquals(c.toInstant(), instant)
    assertEquals(c.getTime().getTime(), instant.toEpochMilli())
    val zdt = c.toZonedDateTime()
    assertEquals(zdt, ZonedDateTime.ofInstant(instant, ZoneId.of("Europe/Warsaw")))

    val g = GregorianCalendar.from(ZonedDateTime.of(LocalDateTime.of(2024, 1, 2, 3, 4, 5, 6000000), ZoneId.of("America/New_York")))
    assertEquals(g.getTimeZone().getID(), "America/New_York")
    assertEquals(g.getTimeInMillis(), Instant.parse("2024-01-02T08:04:05.006Z").toEpochMilli())
    assertEquals(g.get(Calendar.HOUR_OF_DAY), 3)
    assertEquals(g.getFirstDayOfWeek(), Calendar.MONDAY)
    assertEquals(g.getMinimalDaysInFirstWeek(), 4)
    // a pure Gregorian calendar: no Julian dates
    assertEquals(g.getGregorianChange().getTime(), Long.MinValue)

    val old = GregorianCalendar.from(ZonedDateTime.of(LocalDateTime.of(1000, 1, 1, 0, 0), ZoneOffset.UTC))
    assertEquals(old.get(Calendar.YEAR), 1000)
    assertEquals(old.get(Calendar.DAY_OF_MONTH), 1)
    assertEquals(old.toZonedDateTime().getLong(ChronoField.EPOCH_DAY), LocalDate.of(1000, 1, 1).toEpochDay())
  }
}
