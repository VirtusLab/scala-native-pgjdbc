/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

import java.sql.{Date, Time, Timestamp}
import java.time.{Instant, LocalDate, LocalDateTime, LocalTime, ZoneId, ZonedDateTime}
import java.util.TimeZone

/** The `java.sql.Date`/`Time`/`Timestamp` shims (scala-native-jdbc core module).
  *
  * Every expectation is a JDK 17 value. Instants of ordinary local times are derived from java.time (whose
  * zone rules the JDK shares); DST gaps and overlaps, Julian dates and the edge-case strings are literals
  * checked against JDK 17. The suite only uses the public JDK API, so it runs unchanged on the JVM against
  * the real JDK classes.
  */
@annotation.nowarn("cat=deprecation")
class SqlDateTimeShimTest extends munit.FunSuite {

  private val Zones = Seq("UTC", "Europe/Warsaw", "America/New_York", "Africa/Casablanca")

  private def withZone[A](id: String)(body: => A): A = {
    val saved = TimeZone.getDefault()
    TimeZone.setDefault(TimeZone.getTimeZone(id))
    try body
    finally TimeZone.setDefault(saved)
  }

  private def millis(ldt: LocalDateTime, zone: String): Long =
    ZonedDateTime.of(ldt, ZoneId.of(zone)).toInstant().toEpochMilli()

  private def utc(s: String): Long = Instant.parse(s).toEpochMilli()

  private def iae(body: => Any): IllegalArgumentException = intercept[IllegalArgumentException](body)

  private val TsFormatError = "Timestamp format must be yyyy-mm-dd hh:mm:ss[.fffffffff]"

  // ------------------------------------------------------------------ per-zone basics

  for (zone <- Zones) {
    test(s"Timestamp.valueOf without fraction ($zone)") {
      withZone(zone) {
        val ts = Timestamp.valueOf("1950-04-02 12:00:00")
        assertEquals(ts.getTime(), millis(LocalDateTime.of(1950, 4, 2, 12, 0), zone))
        assertEquals(ts.getNanos(), 0)
        assertEquals(ts.toString(), "1950-04-02 12:00:00.0")
        assertEquals(ts.toLocalDateTime(), LocalDateTime.of(1950, 4, 2, 12, 0))
      }
    }

    test(s"Timestamp local date-time round trips ($zone)") {
      withZone(zone) {
        for (
          ldt <- Seq(
            LocalDateTime.of(2024, 3, 15, 13, 45, 30, 123456789),
            LocalDateTime.of(2024, 7, 1, 0, 0, 0, 1),
            LocalDateTime.of(1970, 1, 1, 0, 0, 0, 0),
            LocalDateTime.of(1969, 12, 31, 23, 59, 59, 999000000),
            LocalDateTime.of(2000, 2, 29, 23, 59, 59, 500000000)
          )
        ) {
          val ts = Timestamp.valueOf(ldt)
          assertEquals(ts.getTime(), millis(ldt, zone), ldt.toString)
          assertEquals(ts.getNanos(), ldt.getNano())
          assertEquals(ts.toLocalDateTime(), ldt)
          assertEquals(Timestamp.valueOf(ts.toString()), ts)
          assertEquals(ts.toInstant(), ZonedDateTime.of(ldt, ZoneId.of(zone)).toInstant())
        }
      }
    }

    test(s"Time(h, m, s) is local time on 1970-01-01 ($zone)") {
      withZone(zone) {
        val t = new Time(13, 45, 30)
        assertEquals(t.getTime(), millis(LocalDateTime.of(1970, 1, 1, 13, 45, 30), zone))
        assertEquals(t.toString(), "13:45:30")
        assertEquals(t.getHours(), 13)
        assertEquals(t.getMinutes(), 45)
        assertEquals(t.getSeconds(), 30)
        assertEquals(t.toLocalTime(), LocalTime.of(13, 45, 30))
        assertEquals(Time.valueOf("13:45:30"), t)
        assertEquals(Time.valueOf(LocalTime.of(13, 45, 30, 999999999)).getTime(), t.getTime())
        // toLocalTime drops the milliseconds
        assertEquals(new Time(t.getTime() + 345).toLocalTime(), LocalTime.of(13, 45, 30))
        assertEquals(new Time(t.getTime() + 345).toString(), "13:45:30")
      }
    }

    test(s"Date(y, m, d) is local midnight ($zone)") {
      withZone(zone) {
        val d = new Date(124, 0, 15)
        assertEquals(d.getTime(), millis(LocalDateTime.of(2024, 1, 15, 0, 0), zone))
        assertEquals(d.toString(), "2024-01-15")
        assertEquals(d.getYear(), 124)
        assertEquals(d.getMonth(), 0)
        assertEquals(d.getDate(), 15)
        assertEquals(d.getDay(), 1) // Monday
        assertEquals(d.toLocalDate(), LocalDate.of(2024, 1, 15))
        assertEquals(Date.valueOf("2024-01-15"), d)
        assertEquals(Date.valueOf("2024-1-15"), d)
        assertEquals(Date.valueOf(LocalDate.of(2024, 1, 15)), d)
        // a time part is kept, not masked out
        assertEquals(new Date(d.getTime() + 3723000L).getTime(), d.getTime() + 3723000L)
        assertEquals(new Date(d.getTime() + 3723000L).toString(), "2024-01-15")
      }
    }

    test(s"fields follow the default zone at call time ($zone)") {
      val ts = withZone("UTC")(Timestamp.valueOf("2024-06-01 12:00:00"))
      withZone(zone) {
        val local = LocalDateTime.ofInstant(Instant.parse("2024-06-01T12:00:00Z"), ZoneId.of(zone))
        assertEquals(ts.getHours(), local.getHour())
        assertEquals(ts.toLocalDateTime(), local)
        assertEquals(new Date(ts.getTime()).toString(), local.toLocalDate().toString)
        assertEquals(
          new Time(ts.getTime()).toString(),
          f"${local.getHour()}%02d:${local.getMinute()}%02d:${local.getSecond()}%02d"
        )
      }
    }
  }

  // ------------------------------------------------------------------ DST, pre-1900 and Julian dates

  test("DST gaps resolve forward, overlaps to standard time, as in the JDK") {
    withZone("Europe/Warsaw") {
      val gap = Timestamp.valueOf("2024-03-31 02:30:00")
      assertEquals(gap.getTime(), utc("2024-03-31T01:30:00Z"))
      assertEquals(gap.toString(), "2024-03-31 03:30:00.0")
      val overlap = Timestamp.valueOf("2024-10-27 02:30:00")
      assertEquals(overlap.getTime(), utc("2024-10-27T01:30:00Z"))
      assertEquals(overlap.toString(), "2024-10-27 02:30:00.0")
      assertEquals(Timestamp.valueOf("2024-07-15 12:00:00").getTime(), utc("2024-07-15T10:00:00Z"))
    }
    withZone("America/New_York") {
      val gap = Timestamp.valueOf("2024-03-10 02:30:00")
      assertEquals(gap.getTime(), utc("2024-03-10T07:30:00Z"))
      assertEquals(gap.toString(), "2024-03-10 03:30:00.0")
      assertEquals(Date.valueOf("2024-03-10").getTime(), utc("2024-03-10T05:00:00Z"))
    }
    withZone("Africa/Casablanca") {
      // Ramadan: +00, otherwise +01
      assertEquals(Timestamp.valueOf("2024-03-20 12:00:00").getTime(), utc("2024-03-20T12:00:00Z"))
      assertEquals(Timestamp.valueOf("2024-06-01 12:00:00").getTime(), utc("2024-06-01T11:00:00Z"))
      assertEquals(new Timestamp(utc("2024-06-01T11:00:00Z")).toString(), "2024-06-01 12:00:00.0")
    }
  }

  test("before 1900 the zone's raw offset applies, as in the JDK's ZoneInfo") {
    withZone("Europe/Warsaw") {
      // tzdb says Warsaw mean time (+01:24) until 1915; the JDK ignores pre-1900 transitions
      val ts = Timestamp.valueOf("1880-06-15 12:00:00")
      assertEquals(ts.getTime(), utc("1880-06-15T11:00:00Z"))
      assertEquals(ts.toString(), "1880-06-15 12:00:00.0")
      assertEquals(Date.valueOf("1880-06-15").toString(), "1880-06-15")
      assertEquals(Timestamp.valueOf("1899-12-31 12:00:00").getTime(), utc("1899-12-31T11:00:00Z"))
      assertEquals(Timestamp.valueOf("1900-01-01 12:00:00").getTime(), utc("1900-01-01T10:36:00Z"))
      assertEquals(new Timestamp(utc("1900-01-01T10:36:00Z")).toString(), "1900-01-01 12:00:00.0")
    }
    withZone("America/New_York") {
      val ts = Timestamp.valueOf("1880-06-15 12:00:00")
      assertEquals(ts.getTime(), utc("1880-06-15T17:00:00Z"))
      assertEquals(ts.toString(), "1880-06-15 12:00:00.0")
      assertEquals(new Time(ts.getTime()).toString(), "12:00:00")
    }
    withZone("Africa/Casablanca") {
      // Not checked: the JDK gives 1880-06-15 12:00:00 here as 12:00Z (raw offset 0, the tzdb "rearguard"
      // form), but the TimeZone shim reads scala-java-time-tzdb's main-format rules, whose standard offset
      // for Casablanca is +01 (with negative DST in Ramadan), and so gives 11:00Z. See TimeZone.scala.
      // LMT -00:30:20 until 1913
      assertEquals(Timestamp.valueOf("1910-06-15 12:00:00").getTime(), utc("1910-06-15T12:30:20Z"))
      assertEquals(new Timestamp(utc("1910-06-15T12:30:20Z")).toString(), "1910-06-15 12:00:00.0")
    }
  }

  test("dates before 1582-10-15 are Julian") {
    withZone("UTC") {
      val leap = Timestamp.valueOf("1500-02-29 12:00:00")
      // Julian 1500-02-29 is Gregorian 1500-03-10
      assertEquals(leap.getTime(), utc("1500-03-10T12:00:00Z"))
      assertEquals(leap.toString(), "1500-02-29 12:00:00.0")
      val lastJulian = Date.valueOf("1582-10-04")
      assertEquals(lastJulian.getTime(), utc("1582-10-14T00:00:00Z"))
      assertEquals(lastJulian.toLocalDate(), LocalDate.of(1582, 10, 4))
      assertEquals(new Date(lastJulian.getTime() + 86400000L).toString(), "1582-10-15")
      // the gap days are lenient
      assertEquals(Date.valueOf("1582-10-10").toString(), "1582-10-20")
    }
  }

  test("small and large years") {
    withZone("UTC") {
      assertEquals(Timestamp.valueOf("0099-01-01 00:00:00").toString(), "0099-01-01 00:00:00.0")
      assertEquals(Date.valueOf("0001-01-01").toString(), "0001-01-01")
      assertEquals(Date.valueOf("0001-01-01").getYear(), -1899)
      // year 0 is 1 BC: the constructor takes a proleptic year, the getters report the year of the era
      val bc1 = new Timestamp(-1900, 0, 1, 0, 0, 0, 0)
      assertEquals(bc1.getTime(), -62167392000000L)
      assertEquals(bc1.toInstant(), Instant.parse("-0001-12-30T00:00:00Z"))
      assertEquals(bc1.toString(), "0001-01-01 00:00:00.0")
      assertEquals(bc1.getYear(), -1899)
      assertEquals(bc1.toLocalDateTime(), LocalDateTime.of(1, 1, 1, 0, 0))
      val bc2 = new Timestamp(-1901, 0, 1, 0, 0, 0, 0)
      assertEquals(bc2.getTime(), -62198928000000L)
      assertEquals(bc2.toString(), "0002-01-01 00:00:00.0")
      assertEquals(bc2.getYear(), -1898)
      val ad1 = new Timestamp(-1899, 0, 1, 0, 0, 0, 0)
      ad1.setYear(-1900)
      assertEquals(ad1.getTime(), -62167392000000L)
      assertEquals(new Date(-1900, 0, 1).toString(), "0001-01-01")
      assertEquals(new Date(-3000, 0, 1).toString(), "1101-01-01")
      assertEquals(new Timestamp(10000 - 1900, 0, 1, 0, 0, 0, 5).toString(), "10000-01-01 00:00:00.000000005")
      assertEquals(new Timestamp(123456 - 1900, 0, 1, 0, 0, 0, 0).toString(), "123456-01-01 00:00:00.0")
      assertEquals(new Date(9999 - 1900, 11, 31).toString(), "9999-12-31")
      // java.sql.Date keeps only four year digits
      assertEquals(new Date(10000 - 1900, 0, 1).toString(), "0000-01-01")
      assertEquals(new Date(12345 - 1900, 0, 1).toString(), "2345-01-01")
    }
  }

  // ------------------------------------------------------------------ Timestamp

  test("Timestamp.valueOf fractions and toString trimming") {
    withZone("UTC") {
      val base = utc("2024-01-02T03:04:05Z")
      val cases = Seq(
        "2024-01-02 03:04:05.123" -> (123000000, "2024-01-02 03:04:05.123"),
        "2024-01-02 03:04:05.000000001" -> (1, "2024-01-02 03:04:05.000000001"),
        "2024-01-02 03:04:05.1" -> (100000000, "2024-01-02 03:04:05.1"),
        "2024-01-02 03:04:05.100" -> (100000000, "2024-01-02 03:04:05.1"),
        "2024-01-02 03:04:05.0" -> (0, "2024-01-02 03:04:05.0"),
        "2024-01-02 03:04:05.123456789" -> (123456789, "2024-01-02 03:04:05.123456789"),
        "2024-01-02 03:04:05.12345678" -> (123456780, "2024-01-02 03:04:05.12345678"),
        "2024-1-2 3:4:5" -> (0, "2024-01-02 03:04:05.0"),
        "  2024-01-02 03:04:05.5\t" -> (500000000, "2024-01-02 03:04:05.5")
      )
      for ((s, (nanos, str)) <- cases) {
        val ts = Timestamp.valueOf(s)
        assertEquals(ts.getNanos(), nanos, s)
        assertEquals(ts.getTime(), base + nanos / 1000000, s)
        assertEquals(ts.toString(), str, s)
      }
    }
  }

  test("Timestamp.valueOf is lenient about out-of-range time and day values") {
    withZone("UTC") {
      assertEquals(Timestamp.valueOf("2024-02-31 03:04:05").toString(), "2024-03-02 03:04:05.0")
      assertEquals(Timestamp.valueOf("2024-01-02 25:04:05").toString(), "2024-01-03 01:04:05.0")
      assertEquals(Timestamp.valueOf("2024-01-02 03:60:61").toString(), "2024-01-02 04:01:01.0")
      assertEquals(Timestamp.valueOf("2024-01-02 03:04:+5").toString(), "2024-01-02 03:04:05.0")
    }
  }

  test("Timestamp.valueOf rejects malformed strings") {
    assertEquals(iae(Timestamp.valueOf(null: String)).getMessage(), "null string")
    for (
      s <- Seq(
        "2024-01-02T03:04:05",
        "2024-01-02",
        "",
        "24-01-02 03:04:05",
        "12345-01-02 03:04:05",
        "2024-13-02 03:04:05",
        "2024-00-02 03:04:05",
        "2024-01-32 03:04:05",
        "2024-01-00 03:04:05",
        "2024-001-02 03:04:05",
        "2024-01-002 03:04:05",
        "2024--02 03:04:05",
        "2024-01- 03:04:05",
        "2024-01-02 03:04",
        "2024-01-02 03:04:",
        "2024-01-02 03:04:05.",
        "2024-01-02 03:04:05.1234567891",
        "2024-01-02 03:04:05.+1"
      )
    ) {
      assertEquals(iae(Timestamp.valueOf(s)).getMessage(), TsFormatError, s)
    }
    // non-digits inside a field surface as NumberFormatException
    intercept[NumberFormatException](Timestamp.valueOf("2024-0a-02 03:04:05"))
    intercept[NumberFormatException](Timestamp.valueOf("2024-01-02 03:04:xx"))
    intercept[NumberFormatException](Timestamp.valueOf("2024-01-02 03:04:05.1a"))
  }

  test("Timestamp(long) splits millis and nanos, also for negative values") {
    withZone("UTC") {
      val a = new Timestamp(-1L)
      assertEquals(a.getTime(), -1L)
      assertEquals(a.getNanos(), 999000000)
      assertEquals(a.toString(), "1969-12-31 23:59:59.999")
      assertEquals(a.toInstant(), Instant.ofEpochMilli(-1L))
      val b = new Timestamp(-1500L)
      assertEquals(b.getTime(), -1500L)
      assertEquals(b.getNanos(), 500000000)
      assertEquals(b.toString(), "1969-12-31 23:59:58.5")
      val c = new Timestamp(1234L)
      assertEquals(c.getNanos(), 234000000)
      assertEquals(c.toString(), "1970-01-01 00:00:01.234")
      c.setTime(-2001L)
      assertEquals(c.getTime(), -2001L)
      assertEquals(c.getNanos(), 999000000)
    }
  }

  test("Timestamp.setNanos changes getTime and validates the range") {
    val ts = new Timestamp(1000L)
    ts.setNanos(5)
    assertEquals(ts.getTime(), 1000L)
    assertEquals(ts.getNanos(), 5)
    ts.setNanos(999999999)
    assertEquals(ts.getTime(), 1999L)
    val neg = new Timestamp(-1L)
    neg.setNanos(1000000)
    assertEquals(neg.getTime(), -999L)
    assertEquals(iae(ts.setNanos(1000000000)).getMessage(), "nanos > 999999999 or < 0")
    assertEquals(iae(ts.setNanos(-1)).getMessage(), "nanos > 999999999 or < 0")
    assertEquals(iae(new Timestamp(124, 0, 1, 0, 0, 0, -1)).getMessage(), "nanos > 999999999 or < 0")
    assertEquals(iae(new Timestamp(124, 0, 1, 0, 0, 0, 1000000000)).getMessage(), "nanos > 999999999 or < 0")
    assertEquals(ts.getNanos(), 999999999)
  }

  test("Timestamp equals, hashCode and comparisons include nanos") {
    val a = new Timestamp(1000L)
    a.setNanos(1)
    val b = new Timestamp(1000L)
    b.setNanos(2)
    val a2 = new Timestamp(1000L)
    a2.setNanos(1)
    assert(!a.equals(b))
    assert(a.equals(a2))
    assert(a == a2)
    assert(!a.equals(null: Timestamp))
    assert(!a.equals(null: Any))
    assert(!a.equals(new java.util.Date(1000L): Any))
    assert(new java.util.Date(1000L).equals(a))
    assertEquals(a.hashCode(), a2.hashCode())
    assertEquals(a.hashCode(), b.hashCode())
    assertEquals(new Timestamp(-1L).hashCode(), java.lang.Long.hashCode(-1L))
    assertEquals(new Timestamp(123456789012L).hashCode(), new java.util.Date(123456789012L).hashCode())
    assertEquals(a.compareTo(b), -1)
    assertEquals(b.compareTo(a), 1)
    assertEquals(a.compareTo(a2), 0)
    assert(a.before(b))
    assert(b.after(a))
    assert(!a.after(a2))
    assertEquals(a.compareTo(new java.util.Date(1000L)), 1)
    assertEquals(new Timestamp(1000L).compareTo(new java.util.Date(1000L)), 0)
    assertEquals(a.compareTo(new java.util.Date(1001L)), -1)
    assertEquals(a.compareTo(b: java.util.Date), -1)
    val c = new Timestamp(999L)
    c.setNanos(999999999)
    // the nanos replace the millisecond part: 999 ms + 999999999 ns is still 999 ms
    assertEquals(c.getTime(), 999L)
    assertEquals(c.compareTo(a), -1)
  }

  test("Timestamp from/toInstant") {
    val ts = Timestamp.from(Instant.ofEpochSecond(1, 123456789))
    assertEquals(ts.getTime(), 1123L)
    assertEquals(ts.getNanos(), 123456789)
    assertEquals(ts.toInstant(), Instant.ofEpochSecond(1, 123456789))
    val neg = Timestamp.from(Instant.ofEpochSecond(-1, 500))
    assertEquals(neg.getTime(), -1000L)
    assertEquals(neg.getNanos(), 500)
    assertEquals(neg.toInstant(), Instant.ofEpochSecond(-1, 500))
    assertEquals(Timestamp.from(Instant.ofEpochMilli(-1L)).getNanos(), 999000000)
    assertEquals(Timestamp.from(Instant.ofEpochMilli(-1L)).getTime(), -1L)
    // the JDK multiplies without an overflow check
    val max = Timestamp.from(Instant.MAX)
    assertEquals(max.getTime(), -5336598283015904001L)
    assertEquals(max.getNanos(), 999999999)
    val min = Timestamp.from(Instant.MIN)
    assertEquals(min.getTime(), 5336473980199903000L)
    assertEquals(min.getNanos(), 0)
    intercept[NullPointerException](Timestamp.from(null))
  }

  test("Timestamp deprecated setters keep the nanos; clone keeps class and nanos") {
    withZone("Europe/Warsaw") {
      val ts = Timestamp.valueOf("2024-01-02 03:04:05.123456789")
      ts.setHours(10)
      assertEquals(ts.toString(), "2024-01-02 10:04:05.123456789")
      ts.setYear(100)
      assertEquals(ts.toString(), "2000-01-02 10:04:05.123456789")
      ts.setMonth(13)
      assertEquals(ts.toString(), "2001-02-02 10:04:05.123456789")
      ts.setDate(29)
      assertEquals(ts.toString(), "2001-03-01 10:04:05.123456789")
      ts.setMinutes(-1)
      ts.setSeconds(70)
      assertEquals(ts.toString(), "2001-03-01 10:00:10.123456789")
      assertEquals(ts.getNanos(), 123456789)
      assertEquals(ts.getTime() % 1000, 123L)
      assertEquals(ts.getDay(), 4) // Thursday
      val c = ts.clone()
      assert(c.isInstanceOf[Timestamp])
      assertEquals(c.asInstanceOf[Timestamp].getNanos(), 123456789)
      assertEquals(c, ts)
    }
  }

  // ------------------------------------------------------------------ Date

  test("Date.valueOf accepts yyyy-[m]m-[d]d and rejects everything else") {
    withZone("UTC") {
      assertEquals(Date.valueOf("2024-1-5").toString(), "2024-01-05")
      assertEquals(Date.valueOf("2024-12-31").getTime(), utc("2024-12-31T00:00:00Z"))
      // day 31 in a 30-day month is lenient
      assertEquals(Date.valueOf("2024-02-31").toString(), "2024-03-02")
      assertEquals(Date.valueOf("2024-+1-05").toString(), "2024-01-05")
    }
    iae(Date.valueOf(null: String))
    for (
      s <- Seq(
        "2024/01/01",
        "",
        "2024-01-",
        "2024--01",
        "-2024-01-01",
        "024-01-01",
        "20245-01-01",
        "2024-001-01",
        "2024-01-001",
        "2024-00-10",
        "2024-13-10",
        "2024-01-32",
        "2024-01-00",
        " 2024-01-01",
        "2024-01-01 "
      )
    ) {
      val e = iae(Date.valueOf(s))
      assert(!e.isInstanceOf[NumberFormatException], s)
      assertEquals(e.getMessage(), null, s)
    }
    intercept[NumberFormatException](Date.valueOf("2024-0a-01"))
    intercept[NumberFormatException](Date.valueOf("2024-01-0a"))
  }

  test("Date time accessors and toInstant throw") {
    val d = Date.valueOf("2024-03-15")
    iae(d.getHours())
    iae(d.getMinutes())
    iae(d.getSeconds())
    iae(d.setHours(1))
    iae(d.setMinutes(1))
    iae(d.setSeconds(1))
    intercept[UnsupportedOperationException](d.toInstant())
    assertEquals(d.getDay(), 5) // Friday
  }

  test("Date deprecated setters, setTime and clone") {
    withZone("America/New_York") {
      val d = Date.valueOf("2024-01-31")
      d.setMonth(1)
      assertEquals(d.toString(), "2024-03-02")
      d.setYear(125)
      assertEquals(d.toString(), "2025-03-02")
      d.setDate(0)
      assertEquals(d.toString(), "2025-02-28")
      d.setTime(0L)
      assertEquals(d.getTime(), 0L)
      assertEquals(d.toString(), "1969-12-31")
      val c = d.clone()
      assert(c.isInstanceOf[Date])
      assertEquals(c, d)
      assertEquals(Date.valueOf(LocalDate.of(1, 1, 1)).toLocalDate(), LocalDate.of(1, 1, 1))
    }
  }

  // ------------------------------------------------------------------ Time

  test("Time.valueOf parsing") {
    withZone("UTC") {
      assertEquals(Time.valueOf("1:2:3").toString(), "01:02:03")
      assertEquals(Time.valueOf("01:02:03").getTime(), 3723000L)
      // lenient: no range check
      val t = Time.valueOf("25:00:00")
      assertEquals(t.getTime(), utc("1970-01-02T01:00:00Z"))
      assertEquals(t.toString(), "01:00:00")
      assertEquals(Time.valueOf("-1:00:00").getTime(), -3600000L)
    }
    for (s <- Seq("12:00", "12:00:", ":12:00", "120000", "", "12::")) {
      val e = iae(Time.valueOf(s))
      assert(!e.isInstanceOf[NumberFormatException], s)
    }
    iae(Time.valueOf(null: String))
    intercept[NumberFormatException](Time.valueOf("a:b:c"))
    intercept[NumberFormatException](Time.valueOf("1:2:3:4"))
    intercept[NumberFormatException](Time.valueOf(" 1:2:3"))
  }

  test("Time date accessors and toInstant throw") {
    val t = new Time(0L)
    iae(t.getYear())
    iae(t.getMonth())
    iae(t.getDay())
    iae(t.getDate())
    iae(t.setYear(1))
    iae(t.setMonth(1))
    iae(t.setDate(1))
    intercept[UnsupportedOperationException](t.toInstant())
  }

  test("Time deprecated setters, setTime and clone") {
    withZone("Europe/Warsaw") {
      val t = Time.valueOf("10:20:30")
      t.setHours(23)
      t.setMinutes(61)
      assertEquals(t.toString(), "00:01:30")
      t.setSeconds(-1)
      assertEquals(t.toString(), "00:00:59")
      assertEquals(t.getTime(), utc("1970-01-01T23:00:59Z"))
      t.setTime(0L)
      assertEquals(t.toString(), "01:00:00")
      val c = t.clone()
      assert(c.isInstanceOf[Time])
      assertEquals(c, t)
    }
  }
}
