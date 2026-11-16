/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

import java.text.{DateFormat, FieldPosition, ParseException, ParsePosition, SimpleDateFormat}
import java.time.{Instant, LocalDate, LocalDateTime, ZoneOffset}
import java.util.{Date, Locale, TimeZone}

/** The `java.text.SimpleDateFormat`/`DateFormat` shims (scala-native-jdbc core module).
  *
  * Every expectation is a JDK 17 value: instants are derived from java.time (or, before the Julian-Gregorian
  * cutover, by hand), and the "2001-07-04 12:08:56 PDT" strings are the examples of the JDK's own
  * SimpleDateFormat javadoc (America/Los_Angeles, Locale.US). The suite only uses the public JDK API, so it
  * runs unchanged on the JVM against the real JDK classes.
  */
class SimpleDateFormatShimTest extends munit.FunSuite {

  private val LA = TimeZone.getTimeZone("America/Los_Angeles")
  private val Warsaw = TimeZone.getTimeZone("Europe/Warsaw")
  private val GMT = TimeZone.getTimeZone("GMT")
  private val GMTm8 = TimeZone.getTimeZone("GMT-08:00")
  private val UTC = TimeZone.getTimeZone("UTC")

  private def sdf(pattern: String, zone: TimeZone): SimpleDateFormat = {
    val f = new SimpleDateFormat(pattern, Locale.US)
    f.setTimeZone(zone)
    f
  }

  private def at(iso: String): Date = new Date(Instant.parse(iso).toEpochMilli())

  private def utc(ldt: LocalDateTime): Long = ldt.toInstant(ZoneOffset.UTC).toEpochMilli()

  /** 2024-07-15T10:00:00.123Z (summer) and 2024-01-15T10:00:00.123Z (winter). */
  private val summer = at("2024-07-15T10:00:00.123Z")
  private val winter = at("2024-01-15T10:00:00.123Z")

  /** The JDK javadoc's example instant: 2001-07-04 12:08:56.235 PDT. */
  private val javadoc = at("2001-07-04T19:08:56.235Z")

  // ------------------------------------------------------------------ the patterns the pgjdbc tests use

  test("yyyy-MM-dd HH:mm:ss: format in several zones") {
    val p = "yyyy-MM-dd HH:mm:ss"
    assertEquals(sdf(p, LA).format(summer), "2024-07-15 03:00:00")
    assertEquals(sdf(p, LA).format(winter), "2024-01-15 02:00:00")
    assertEquals(sdf(p, Warsaw).format(summer), "2024-07-15 12:00:00")
    assertEquals(sdf(p, Warsaw).format(winter), "2024-01-15 11:00:00")
    assertEquals(sdf(p, GMT).format(summer), "2024-07-15 10:00:00")
    assertEquals(sdf(p, GMTm8).format(summer), "2024-07-15 02:00:00")
    assertEquals(sdf(p, UTC).format(winter), "2024-01-15 10:00:00")
  }

  test("yyyy-MM-dd HH:mm:ss: parse and round-trip in several zones") {
    val p = "yyyy-MM-dd HH:mm:ss"
    assertEquals(sdf(p, LA).parse("2024-07-15 03:00:00").getTime(), at("2024-07-15T10:00:00Z").getTime())
    assertEquals(sdf(p, LA).parse("2024-01-15 02:00:00").getTime(), at("2024-01-15T10:00:00Z").getTime())
    assertEquals(sdf(p, Warsaw).parse("2024-07-15 12:00:00").getTime(), at("2024-07-15T10:00:00Z").getTime())
    assertEquals(sdf(p, Warsaw).parse("2024-01-15 11:00:00").getTime(), at("2024-01-15T10:00:00Z").getTime())
    assertEquals(sdf(p, GMT).parse("2024-07-15 10:00:00").getTime(), at("2024-07-15T10:00:00Z").getTime())
    assertEquals(sdf(p, GMTm8).parse("2024-07-15 02:00:00").getTime(), at("2024-07-15T10:00:00Z").getTime())
    for (zone <- Seq(LA, Warsaw, GMT, GMTm8); s <- Seq("1999-12-31 23:59:59", "2024-02-29 00:00:00")) {
      val f = sdf(p, zone)
      assertEquals(f.format(f.parse(s)), s, s"${zone.getID()} $s")
    }
  }

  test("y-M-d H:m:s: parse and format without padding") {
    val f = sdf("y-M-d H:m:s", LA)
    val d = f.parse("1950-2-7 15:0:0")
    assertEquals(d.getTime(), at("1950-02-07T23:00:00Z").getTime())
    assertEquals(f.format(d), "1950-2-7 15:0:0")
    assertEquals(sdf("y-M-d H:m:s", Warsaw).parse("2000-7-7 15:0:0").getTime(), at("2000-07-07T13:00:00Z").getTime())
    // padded input is accepted too
    assertEquals(f.parse("1950-02-07 15:00:00").getTime(), d.getTime())
  }

  test("y-M-d H:m:s z: the zone in the text wins over the formatter's zone") {
    for (zone <- Seq(LA, Warsaw, GMT, GMTm8)) {
      val f = sdf("y-M-d H:m:s z", zone)
      assertEquals(f.parse("1950-2-7 15:0:0 GMT-08:00").getTime(), at("1950-02-07T23:00:00Z").getTime())
      assertEquals(f.parse("2000-2-7 15:0:0 GMT").getTime(), at("2000-02-07T15:00:00Z").getTime())
      assertEquals(f.parse("2000-7-7 15:0:0 GMT").getTime(), at("2000-07-07T15:00:00Z").getTime())
      assertEquals(f.parse("2000-7-7 15:0:0 GMT+05:30").getTime(), at("2000-07-07T09:30:00Z").getTime())
      assertEquals(f.parse("2000-7-7 15:0:0 GMT+5:30").getTime(), at("2000-07-07T09:30:00Z").getTime())
      assertEquals(f.parse("2000-7-7 15:0:0 -0800").getTime(), at("2000-07-07T23:00:00Z").getTime())
      assertEquals(f.parse("2000-7-7 15:0:0 +0130").getTime(), at("2000-07-07T13:30:00Z").getTime())
    }
  }

  test("y-M-d H:m:s z: zone names") {
    val f = sdf("y-M-d H:m:s z", Warsaw)
    assertEquals(f.parse("2000-2-7 15:0:0 UTC").getTime(), at("2000-02-07T15:00:00Z").getTime())
    assertEquals(f.parse("2000-2-7 15:0:0 PST").getTime(), at("2000-02-07T23:00:00Z").getTime())
    assertEquals(f.parse("2000-7-7 15:0:0 PDT").getTime(), at("2000-07-07T22:00:00Z").getTime())
    assertEquals(f.parse("2000-7-7 15:0:0 CEST").getTime(), at("2000-07-07T13:00:00Z").getTime())
    assertEquals(f.parse("2000-2-7 15:0:0 Pacific Standard Time").getTime(), at("2000-02-07T23:00:00Z").getTime())
    // a parsed zone name becomes the formatter's zone, as in the JDK
    assertEquals(f.getTimeZone().getID(), "America/Los_Angeles")
  }

  test("yyyy-MM-dd HH:mm:ss.SSS Z after setTimeZone") {
    val p = "yyyy-MM-dd HH:mm:ss.SSS Z"
    assertEquals(sdf(p, LA).format(summer), "2024-07-15 03:00:00.123 -0700")
    assertEquals(sdf(p, LA).format(winter), "2024-01-15 02:00:00.123 -0800")
    assertEquals(sdf(p, Warsaw).format(summer), "2024-07-15 12:00:00.123 +0200")
    assertEquals(sdf(p, Warsaw).format(winter), "2024-01-15 11:00:00.123 +0100")
    assertEquals(sdf(p, GMT).format(summer), "2024-07-15 10:00:00.123 +0000")
    assertEquals(sdf(p, GMTm8).format(summer), "2024-07-15 02:00:00.123 -0800")
    assertEquals(sdf(p, TimeZone.getTimeZone("Asia/Kolkata")).format(summer), "2024-07-15 15:30:00.123 +0530")
    assertEquals(sdf(p, TimeZone.getTimeZone("GMT-03:30")).format(summer), "2024-07-15 06:30:00.123 -0330")
    // and back
    for (zone <- Seq(LA, Warsaw, GMT, GMTm8)) {
      val f = sdf(p, zone)
      assertEquals(f.parse(f.format(summer)).getTime(), summer.getTime(), zone.getID())
      assertEquals(GMT.getID(), "GMT")
      assertEquals(sdf(p, GMT).parse(f.format(winter)).getTime(), winter.getTime(), zone.getID())
    }
  }

  test("HH:mm:ss.SSS Z after setTimeZone") {
    val p = "HH:mm:ss.SSS Z"
    assertEquals(sdf(p, LA).format(summer), "03:00:00.123 -0700")
    assertEquals(sdf(p, Warsaw).format(winter), "11:00:00.123 +0100")
    assertEquals(sdf(p, GMT).format(summer), "10:00:00.123 +0000")
    assertEquals(sdf(p, GMTm8).format(summer), "02:00:00.123 -0800")
    // a time alone is a time on 1970-01-01
    assertEquals(sdf(p, LA).parse("03:00:00.123 -0700").getTime(), 10 * 3600000L + 123)
  }

  // ------------------------------------------------------------------ the JDK javadoc examples

  test("the JDK javadoc examples (America/Los_Angeles, Locale.US)") {
    val examples = Seq(
      "yyyy.MM.dd G 'at' HH:mm:ss z" -> "2001.07.04 AD at 12:08:56 PDT",
      "EEE, MMM d, ''yy" -> "Wed, Jul 4, '01",
      "h:mm a" -> "12:08 PM",
      "hh 'o''clock' a, zzzz" -> "12 o'clock PM, Pacific Daylight Time",
      "K:mm a, z" -> "0:08 PM, PDT",
      "yyyyy.MMMMM.dd GGG hh:mm aaa" -> "02001.July.04 AD 12:08 PM",
      "EEE, d MMM yyyy HH:mm:ss Z" -> "Wed, 4 Jul 2001 12:08:56 -0700",
      "yyMMddHHmmssZ" -> "010704120856-0700",
      "yyyy-MM-dd'T'HH:mm:ss.SSSZ" -> "2001-07-04T12:08:56.235-0700",
      "yyyy-MM-dd'T'HH:mm:ss.SSSXXX" -> "2001-07-04T12:08:56.235-07:00",
      "YYYY-'W'ww-u" -> "2001-W27-3"
    )
    for ((pattern, expected) <- examples)
      assertEquals(sdf(pattern, LA).format(javadoc), expected, pattern)
  }

  test("the JDK javadoc examples parse back") {
    val second = javadoc.getTime() - 235
    val minute = second - 56000
    val back = Seq(
      "yyyy.MM.dd G 'at' HH:mm:ss z" -> second,
      "EEE, d MMM yyyy HH:mm:ss Z" -> second,
      "yyMMddHHmmssZ" -> second,
      "yyyy-MM-dd'T'HH:mm:ss.SSSZ" -> javadoc.getTime(),
      "yyyy-MM-dd'T'HH:mm:ss.SSSXXX" -> javadoc.getTime(),
      "yyyyy.MMMMM.dd GGG hh:mm aaa" -> minute
    )
    for ((pattern, expected) <- back) {
      val f = sdf(pattern, Warsaw)
      val text = sdf(pattern, LA).format(javadoc)
      val g = sdf(pattern, LA)
      assertEquals(g.parse(text).getTime(), expected, pattern)
      if (pattern.contains("Z") || pattern.contains("X") || pattern.contains("z"))
        assertEquals(f.parse(text).getTime(), expected, s"$pattern in Warsaw")
    }
  }

  // ------------------------------------------------------------------ pattern letters

  test("every pattern letter") {
    val f = sdf("G y Y M L w W D d F E u a H k K h m s S z Z X", GMT)
    // 2024-07-15 is a Monday, day 197; US weeks start on Sunday with 1 minimal day
    assertEquals(f.format(summer), "AD 2024 2024 7 7 29 3 197 15 3 Mon 1 AM 10 10 10 10 0 0 123 GMT +0000 Z")
    val midnight = sdf("hh a|kk|KK|HH|h", GMT).format(at("2024-07-15T00:30:00Z"))
    assertEquals(midnight, "12 AM|24|00|00|12")
    val noon = sdf("hh a|kk|KK|HH|K", GMT).format(at("2024-07-15T12:30:00Z"))
    assertEquals(noon, "12 PM|12|00|12|0")
    assertEquals(sdf("EEEE MMMM MMM MM M", GMT).format(summer), "Monday July Jul 07 7")
    assertEquals(sdf("LLLL LLL LL", GMT).format(summer), "July Jul 07")
    assertEquals(sdf("MMMM", GMT).format(winter), "January")
    assertEquals(sdf("GGGG", GMT).format(summer), "AD")
    assertEquals(sdf("DDD SSSS ss", GMT).format(at("2024-01-05T00:00:07.045Z")), "005 0045 07")
  }

  test("year counts: yy clips, y and yyy print every digit, yyyyy pads") {
    val d = at("2024-07-15T10:00:00Z")
    assertEquals(sdf("yy", GMT).format(d), "24")
    assertEquals(sdf("y", GMT).format(d), "2024")
    assertEquals(sdf("yyy", GMT).format(d), "2024")
    assertEquals(sdf("yyyyy", GMT).format(d), "02024")
    assertEquals(sdf("yy", GMT).format(at("2005-07-15T10:00:00Z")), "05")
    assertEquals(sdf("yyyy", GMT).format(at("0099-07-15T10:00:00Z")), "0099")
  }

  test("zone formats: z, zzzz, Z, X, XX, XXX") {
    def fmt(p: String, z: TimeZone, d: Date) = sdf(p, z).format(d)
    assertEquals(fmt("z", LA, summer), "PDT")
    assertEquals(fmt("z", LA, winter), "PST")
    assertEquals(fmt("zzzz", LA, winter), "Pacific Standard Time")
    assertEquals(fmt("z", Warsaw, summer), "CEST")
    assertEquals(fmt("z", Warsaw, winter), "CET")
    assertEquals(fmt("z", GMT, summer), "GMT")
    assertEquals(fmt("z", UTC, summer), "UTC")
    assertEquals(fmt("z", GMTm8, summer), "GMT-08:00")
    assertEquals(fmt("zzzz", GMTm8, summer), "GMT-08:00")
    assertEquals(fmt("X|XX|XXX", LA, summer), "-07|-0700|-07:00")
    assertEquals(fmt("X|XX|XXX", Warsaw, winter), "+01|+0100|+01:00")
    assertEquals(fmt("X|XX|XXX", GMT, summer), "Z|Z|Z")
    assertEquals(fmt("X|XX|XXX", TimeZone.getTimeZone("Asia/Kolkata"), summer), "+05|+0530|+05:30")
  }

  test("zone parsing: Z accepts RFC 822 and GMT forms, X accepts ISO 8601 forms") {
    val z = sdf("yyyy-MM-dd HH:mm Z", Warsaw)
    assertEquals(z.parse("2024-07-15 03:00 -0700").getTime(), at("2024-07-15T10:00:00Z").getTime())
    assertEquals(z.parse("2024-07-15 03:00 GMT-07:00").getTime(), at("2024-07-15T10:00:00Z").getTime())
    // RFC 822 needs four digits without a colon
    intercept[ParseException](z.parse("2024-07-15 03:00 -07:00"))

    val x3 = sdf("yyyy-MM-dd HH:mm XXX", Warsaw)
    assertEquals(x3.parse("2024-07-15 03:00 -07:00").getTime(), at("2024-07-15T10:00:00Z").getTime())
    assertEquals(x3.parse("2024-07-15 10:00 Z").getTime(), at("2024-07-15T10:00:00Z").getTime())
    intercept[ParseException](x3.parse("2024-07-15 03:00 -0700"))
    val x2 = sdf("yyyy-MM-dd HH:mm XX", Warsaw)
    assertEquals(x2.parse("2024-07-15 03:00 -0700").getTime(), at("2024-07-15T10:00:00Z").getTime())
    val x1 = sdf("yyyy-MM-dd HH:mm X", Warsaw)
    assertEquals(x1.parse("2024-07-15 03:00 -07").getTime(), at("2024-07-15T10:00:00Z").getTime())
  }

  test("text fields parse case-insensitively in long and short forms") {
    val f = sdf("EEE, d MMM yyyy HH:mm:ss Z", GMT)
    assertEquals(f.parse("Mon, 15 Jul 2024 10:00:00 +0000").getTime(), at("2024-07-15T10:00:00Z").getTime())
    assertEquals(f.parse("monday, 15 JULY 2024 10:00:00 +0000").getTime(), at("2024-07-15T10:00:00Z").getTime())
    val g = sdf("MMMM d, yyyy h:mm a", GMT)
    assertEquals(g.parse("July 15, 2024 2:30 PM").getTime(), at("2024-07-15T14:30:00Z").getTime())
    assertEquals(g.parse("Jul 15, 2024 12:30 am").getTime(), at("2024-07-15T00:30:00Z").getTime())
    assertEquals(sdf("yyyy G", GMT).parse("2024 AD").getTime(), at("2024-01-01T00:00:00Z").getTime())
  }

  test("contiguous digits obey the letter counts") {
    val f = sdf("yyyyMMddHHmmss", GMT)
    assertEquals(f.parse("20240715103000").getTime(), at("2024-07-15T10:30:00Z").getTime())
    assertEquals(f.format(at("2024-07-15T10:30:00Z")), "20240715103000")
  }

  // ------------------------------------------------------------------ two-digit years

  test("yy parses into the century starting 80 years before construction") {
    val f = sdf("yy-MM-dd", GMT)
    val thisYear = java.time.Year.now(ZoneOffset.UTC).getValue()
    val startYear = thisYear - 80
    // a two-digit year past the start year's is in the start year's century
    val yy = (startYear + 1) % 100
    val parsed = f.parse(f"$yy%02d-06-15")
    assertEquals(sdf("yyyy", GMT).format(parsed), (startYear + 1).toString)
    // one below it is in the next century
    val prev = (startYear + 99) % 100
    assertEquals(sdf("yyyy", GMT).format(f.parse(f"$prev%02d-06-15")), (startYear + 99).toString)
  }

  test("set2DigitYearStart: the 80-20 window and the ambiguous start year") {
    val f = sdf("yy-MM-dd", GMT)
    f.set2DigitYearStart(at("1950-06-15T00:00:00Z"))
    assertEquals(f.get2DigitYearStart().getTime(), at("1950-06-15T00:00:00Z").getTime())
    assertEquals(f.parse("49-12-31").getTime(), at("2049-12-31T00:00:00Z").getTime())
    assertEquals(f.parse("51-01-01").getTime(), at("1951-01-01T00:00:00Z").getTime())
    assertEquals(f.parse("99-01-01").getTime(), at("1999-01-01T00:00:00Z").getTime())
    assertEquals(f.parse("00-01-01").getTime(), at("2000-01-01T00:00:00Z").getTime())
    // 50 is ambiguous: 1950 on or after the start, else 2050
    assertEquals(f.parse("50-07-01").getTime(), at("1950-07-01T00:00:00Z").getTime())
    assertEquals(f.parse("50-01-01").getTime(), at("2050-01-01T00:00:00Z").getTime())
    // three digits or more are literal
    assertEquals(f.parse("2050-01-01").getTime(), at("2050-01-01T00:00:00Z").getTime())
    // (Julian 49-12-31 is proleptic Gregorian 49-12-29)
    assertEquals(sdf("yyyy-MM-dd", GMT).parse("49-12-31").getTime(), utc(LocalDateTime.of(49, 12, 29, 0, 0)))
  }

  // ------------------------------------------------------------------ calendar edge cases

  test("pre-1900 dates: the zone's standard offset (the JDK ignores earlier transitions)") {
    val p = "yyyy-MM-dd HH:mm:ss"
    val warsaw = sdf(p, Warsaw).parse("1850-06-15 12:00:00")
    assertEquals(warsaw.getTime(), utc(LocalDateTime.of(1850, 6, 15, 11, 0)))
    assertEquals(sdf(p, Warsaw).format(warsaw), "1850-06-15 12:00:00")
    val la = sdf(p, LA).parse("1850-06-15 12:00:00")
    assertEquals(la.getTime(), utc(LocalDateTime.of(1850, 6, 15, 20, 0)))
    assertEquals(sdf("yyyy-MM-dd HH:mm:ss Z", LA).format(la), "1850-06-15 12:00:00 -0800")
    val tz = sdf("y-M-d H:m:s z", Warsaw).parse("1850-2-7 15:0:0 GMT-08:00")
    assertEquals(tz.getTime(), utc(LocalDateTime.of(1850, 2, 7, 23, 0)))
  }

  test("dates before the Gregorian cutover are Julian") {
    // Julian 1500-03-01 is Gregorian 1500-03-11 (10 days apart after the Julian-only 1500-02-29)
    val d = sdf("yyyy-MM-dd HH:mm:ss", GMT).parse("1500-03-01 00:00:00")
    assertEquals(d.getTime(), LocalDate.of(1500, 3, 11).toEpochDay() * 86400000L)
    assertEquals(sdf("yyyy-MM-dd", GMT).format(d), "1500-03-01")
    // BC years
    assertEquals(sdf("yyyy G", GMT).format(new Date(LocalDate.of(-100, 6, 1).toEpochDay() * 86400000L)), "0101 BC")
  }

  test("DST gap: a missing local time moves forward by the gap") {
    val p = "yyyy-MM-dd HH:mm:ss"
    val w = sdf(p, Warsaw)
    val gap = w.parse("2024-03-31 02:30:00")
    assertEquals(gap.getTime(), at("2024-03-31T01:30:00Z").getTime())
    assertEquals(w.format(gap), "2024-03-31 03:30:00")
    val la = sdf(p, LA)
    val laGap = la.parse("2024-03-10 02:30:00")
    assertEquals(laGap.getTime(), at("2024-03-10T10:30:00Z").getTime())
    assertEquals(la.format(laGap), "2024-03-10 03:30:00")
  }

  test("DST overlap: a repeated local time is read as standard time") {
    val p = "yyyy-MM-dd HH:mm:ss Z"
    val w = sdf("yyyy-MM-dd HH:mm:ss", Warsaw).parse("2024-10-27 02:30:00")
    assertEquals(w.getTime(), at("2024-10-27T01:30:00Z").getTime())
    assertEquals(sdf(p, Warsaw).format(w), "2024-10-27 02:30:00 +0100")
    assertEquals(sdf(p, Warsaw).format(at("2024-10-27T00:30:00Z")), "2024-10-27 02:30:00 +0200")
    val la = sdf("yyyy-MM-dd HH:mm:ss", LA).parse("2024-11-03 01:30:00")
    assertEquals(la.getTime(), at("2024-11-03T09:30:00Z").getTime())
    assertEquals(sdf(p, LA).format(la), "2024-11-03 01:30:00 -0800")
    // an explicit offset selects either instant
    assertEquals(sdf(p, LA).parse("2024-11-03 01:30:00 -0700").getTime(), at("2024-11-03T08:30:00Z").getTime())
  }

  test("lenient by default; non-lenient parsing rejects out-of-range fields") {
    val f = sdf("yyyy-MM-dd HH:mm:ss", GMT)
    assert(f.isLenient())
    assertEquals(f.parse("2024-02-30 00:00:00").getTime(), at("2024-03-01T00:00:00Z").getTime())
    assertEquals(f.parse("2024-01-01 25:00:00").getTime(), at("2024-01-02T01:00:00Z").getTime())
    f.setLenient(false)
    assert(!f.isLenient())
    val e = intercept[ParseException](f.parse("2024-02-30 00:00:00"))
    assertEquals(e.getMessage(), "Unparseable date: \"2024-02-30 00:00:00\"")
    assertEquals(e.getErrorOffset(), 19)
  }

  // ------------------------------------------------------------------ API

  test("ParseException: message and error offset") {
    val f = sdf("yyyy-MM-dd HH:mm:ss", GMT)
    val e1 = intercept[ParseException](f.parse("garbage"))
    assertEquals(e1.getMessage(), "Unparseable date: \"garbage\"")
    assertEquals(e1.getErrorOffset(), 0)
    val e2 = intercept[ParseException](f.parse("2024-07-15 10:00"))
    assertEquals(e2.getErrorOffset(), 16)
    val e3 = intercept[ParseException](f.parse("2024/07/15 10:00:00"))
    assertEquals(e3.getErrorOffset(), 4)
    val e4 = intercept[ParseException](f.parse(""))
    assertEquals(e4.getErrorOffset(), 0)
    val e5 = intercept[ParseException](sdf("y-M-d H:m:s z", GMT).parse("2000-2-7 15:0:0 XYZ"))
    assertEquals(e5.getErrorOffset(), 16)
  }

  test("parse(String, ParsePosition) stops after the pattern") {
    val f = sdf("yyyy-MM-dd HH:mm:ss", GMT)
    val pos = new ParsePosition(3)
    val d = f.parse("-> 2024-07-15 10:00:00 trailing", pos)
    assertEquals(d.getTime(), at("2024-07-15T10:00:00Z").getTime())
    assertEquals(pos.getIndex(), 22)
    assertEquals(pos.getErrorIndex(), -1)
    val bad = new ParsePosition(0)
    assertEquals(f.parse("2024-xx", bad), null)
    assertEquals(bad.getIndex(), 0)
    assertEquals(bad.getErrorIndex(), 5)
    assertEquals(f.parseObject("2024-07-15 10:00:00"), at("2024-07-15T10:00:00Z"))
  }

  test("format(Object) takes a Date or a Number of milliseconds") {
    val f = sdf("yyyy-MM-dd HH:mm:ss", GMT)
    assertEquals(f.format(summer: AnyRef), "2024-07-15 10:00:00")
    assertEquals(f.format(java.lang.Long.valueOf(summer.getTime())), "2024-07-15 10:00:00")
    assertEquals(f.format(Integer.valueOf(0)), "1970-01-01 00:00:00")
    assertEquals(f.format(new java.sql.Timestamp(summer.getTime())), "2024-07-15 10:00:00")
    val e = intercept[IllegalArgumentException](f.format("2024": AnyRef))
    assertEquals(e.getMessage(), "Cannot format given Object as a Date")
    val sb = f.format(summer, new StringBuffer("at "), new FieldPosition(0))
    assertEquals(sb.toString(), "at 2024-07-15 10:00:00")
  }

  test("FieldPosition reports the first occurrence of a field") {
    val f = sdf("yyyy-MM-dd HH:mm:ss", GMT)
    val year = new FieldPosition(DateFormat.YEAR_FIELD)
    f.format(summer, new StringBuffer(), year)
    assertEquals((year.getBeginIndex(), year.getEndIndex()), (0, 4))
    val month = new FieldPosition(DateFormat.Field.MONTH)
    f.format(summer, new StringBuffer(), month)
    assertEquals((month.getBeginIndex(), month.getEndIndex()), (5, 7))
    val hour = new FieldPosition(DateFormat.HOUR_OF_DAY0_FIELD)
    f.format(summer, new StringBuffer("xx"), hour)
    assertEquals((hour.getBeginIndex(), hour.getEndIndex()), (13, 15))
    val absent = new FieldPosition(DateFormat.ERA_FIELD)
    f.format(summer, new StringBuffer(), absent)
    assertEquals((absent.getBeginIndex(), absent.getEndIndex()), (0, 0))
  }

  test("the calendar takes the default time zone at construction") {
    val saved = TimeZone.getDefault()
    try {
      TimeZone.setDefault(LA)
      val f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
      TimeZone.setDefault(Warsaw)
      assertEquals(f.getTimeZone().getID(), "America/Los_Angeles")
      assertEquals(f.format(summer), "2024-07-15 03:00:00")
      assertEquals(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(summer), "2024-07-15 12:00:00")
      // getTimeZone is the calendar's zone, not a copy of the default
      f.setTimeZone(GMTm8)
      assertEquals(f.getTimeZone(), f.getCalendar().getTimeZone())
      assertEquals(f.format(summer), "2024-07-15 02:00:00")
    } finally TimeZone.setDefault(saved)
  }

  test("quotes and literals") {
    val f = sdf("'Date:' yyyy-MM-dd 'at' HH 'o''clock' ''", GMT)
    assertEquals(f.format(summer), "Date: 2024-07-15 at 10 o'clock '")
    assertEquals(f.parse("Date: 2024-07-15 at 10 o'clock '").getTime(), at("2024-07-15T10:00:00Z").getTime())
    assertEquals(sdf("yyyy'年'MM'月'dd'日'", GMT).format(summer), "2024年07月15日")
    assertEquals(sdf("yyyy年MM月dd日", GMT).format(summer), "2024年07月15日")
    assertEquals(sdf("''''", GMT).format(summer), "''")
  }

  test("invalid patterns are rejected") {
    assertEquals(
      intercept[IllegalArgumentException](new SimpleDateFormat("yyyy-MM-dd q")).getMessage(),
      "Illegal pattern character 'q'"
    )
    assertEquals(intercept[IllegalArgumentException](new SimpleDateFormat("'abc")).getMessage(), "Unterminated quote")
    assertEquals(
      intercept[IllegalArgumentException](new SimpleDateFormat("XXXX")).getMessage(),
      "invalid ISO 8601 format: length=4"
    )
    intercept[NullPointerException](new SimpleDateFormat(null: String))
    val f = new SimpleDateFormat("yyyy")
    intercept[IllegalArgumentException](f.applyPattern("bad j"))
    assertEquals(f.toPattern(), "yyyy")
  }

  test("toPattern, applyPattern, toLocalizedPattern") {
    val f = sdf("yyyy-MM-dd", GMT)
    assertEquals(f.toPattern(), "yyyy-MM-dd")
    f.applyPattern("dd/MM/yy HH:mm")
    assertEquals(f.toPattern(), "dd/MM/yy HH:mm")
    assertEquals(f.format(summer), "15/07/24 10:00")
    assertEquals(f.toLocalizedPattern(), "dd/MM/yy HH:mm")
    f.applyLocalizedPattern("yyyy")
    assertEquals(f.toPattern(), "yyyy")
  }

  test("clone, equals and hashCode") {
    val f = sdf("yyyy-MM-dd HH:mm:ss", GMT)
    val g = f.clone().asInstanceOf[SimpleDateFormat]
    assertEquals(g, f)
    assertEquals(g.hashCode(), f.hashCode())
    assertEquals(f.hashCode(), "yyyy-MM-dd HH:mm:ss".hashCode())
    g.setTimeZone(LA)
    assertNotEquals(g, f)
    assertEquals(f.format(summer), "2024-07-15 10:00:00")
    assertEquals(g.format(summer), "2024-07-15 03:00:00")
    assertNotEquals(sdf("yyyy", GMT), sdf("yy", GMT))
  }

  test("DateFormat factories and the default constructor use the JDK's English patterns") {
    val f = new SimpleDateFormat()
    f.setTimeZone(GMT)
    assertEquals(f.toPattern(), "M/d/yy, h:mm a")
    assertEquals(f.format(summer), "7/15/24, 10:00 AM")
    val d = DateFormat.getDateInstance(DateFormat.SHORT, Locale.US)
    d.setTimeZone(GMT)
    assertEquals(d.format(summer), "7/15/24")
    intercept[IllegalArgumentException](DateFormat.getTimeInstance(7, Locale.US))
  }

  test("setDateFormatSymbols switches to the given names") {
    val f = sdf("MMM", GMT)
    val symbols = f.getDateFormatSymbols()
    symbols.setShortMonths(Array("sty", "lut", "mar", "kwi", "maj", "cze", "lip", "sie", "wrz", "paź", "lis", "gru", ""))
    f.setDateFormatSymbols(symbols)
    assertEquals(f.format(summer), "lip")
    assertEquals(sdf("MMM", GMT).format(summer), "Jul")
  }
}
