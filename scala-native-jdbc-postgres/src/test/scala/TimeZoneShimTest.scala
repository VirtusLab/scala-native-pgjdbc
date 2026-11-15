/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

import java.nio.file.Files
import java.time.{Instant, LocalDateTime, ZoneId, ZoneOffset}
import java.util.TimeZone

import com.github.lolgab.jdbc.internal.SystemTimeZone

/** scala-java-time-tzdb and the system default time-zone shim. */
class TimeZoneShimTest extends munit.FunSuite {

  test("ZoneId.of resolves IANA zones from tzdb") {
    for (
      id <- Seq(
        "Europe/Warsaw",
        "America/New_York",
        "Asia/Kolkata",
        "Australia/Lord_Howe",
        "America/Sao_Paulo",
        "Pacific/Chatham",
        "UTC",
        "Etc/GMT+5"
      )
    ) {
      assertEquals(ZoneId.of(id).getId(), id)
    }
  }

  test("tzdb rules carry DST transitions") {
    val warsaw = ZoneId.of("Europe/Warsaw").getRules()
    assertEquals(
      warsaw.getOffset(LocalDateTime.of(2024, 1, 15, 12, 0)),
      ZoneOffset.ofHours(1)
    )
    assertEquals(
      warsaw.getOffset(LocalDateTime.of(2024, 7, 15, 12, 0)),
      ZoneOffset.ofHours(2)
    )
    val ny = ZoneId.of("America/New_York").getRules()
    assertEquals(
      ny.getOffset(Instant.parse("2024-07-01T00:00:00Z")),
      ZoneOffset.ofHours(-4)
    )
    assertEquals(
      ZoneId.of("Asia/Kolkata").getRules().getOffset(Instant.EPOCH),
      ZoneOffset.ofHoursMinutes(5, 30)
    )
  }

  test("parseTz: IANA names, UTC, ':' and posix/ prefixes") {
    assertEquals(SystemTimeZone.parseTz("Europe/Warsaw"), Some("Europe/Warsaw"))
    assertEquals(SystemTimeZone.parseTz(":Europe/Warsaw"), Some("Europe/Warsaw"))
    assertEquals(
      SystemTimeZone.parseTz("posix/America/New_York"),
      Some("America/New_York")
    )
    assertEquals(
      SystemTimeZone.parseTz(":posix/Asia/Tokyo"),
      Some("Asia/Tokyo")
    )
    assertEquals(SystemTimeZone.parseTz("UTC"), Some("UTC"))
    assertEquals(SystemTimeZone.parseTz(":UTC"), Some("UTC"))
    assertEquals(SystemTimeZone.parseTz("GMT"), Some("GMT"))
    assertEquals(SystemTimeZone.parseTz("Etc/UTC"), Some("Etc/UTC"))
  }

  test("parseTz: zoneinfo paths, legacy IDs and custom offsets") {
    assertEquals(
      SystemTimeZone.parseTz("/usr/share/zoneinfo/Europe/Berlin"),
      Some("Europe/Berlin")
    )
    assertEquals(
      SystemTimeZone.parseTz(":/usr/share/zoneinfo/posix/Europe/Paris"),
      Some("Europe/Paris")
    )
    assertEquals(SystemTimeZone.parseTz("EST5EDT"), Some("EST5EDT"))
    assertEquals(SystemTimeZone.parseTz("PST"), Some("America/Los_Angeles"))
    assertEquals(SystemTimeZone.parseTz("GMT+2"), Some("GMT+02:00"))
    assertEquals(SystemTimeZone.parseTz("UTC-03:30"), Some("UTC-03:30"))
    assertEquals(SystemTimeZone.parseTz("+05:00"), Some("GMT+05:00"))
    assertEquals(SystemTimeZone.parseTz("Z"), Some("UTC"))
  }

  test("parseTz: empty, unknown and POSIX rule strings are rejected") {
    assertEquals(SystemTimeZone.parseTz(null), None)
    assertEquals(SystemTimeZone.parseTz(""), None)
    assertEquals(SystemTimeZone.parseTz(":"), None)
    assertEquals(SystemTimeZone.parseTz("Mars/Olympus_Mons"), None)
    assertEquals(SystemTimeZone.parseTz("CET-1CEST,M3.5.0,M10.5.0/3"), None)
    assertEquals(SystemTimeZone.parseTz("/etc/nonsense"), None)
  }

  test("/etc/localtime symlink targets") {
    // macOS
    assertEquals(
      SystemTimeZone.zoneIdFromZoneinfoPath(
        "/var/db/timezone/zoneinfo/Europe/Warsaw"
      ),
      Some("Europe/Warsaw")
    )
    // Linux, absolute and relative
    assertEquals(
      SystemTimeZone.zoneIdFromZoneinfoPath("/usr/share/zoneinfo/Asia/Tokyo"),
      Some("Asia/Tokyo")
    )
    assertEquals(
      SystemTimeZone.zoneIdFromZoneinfoPath(
        "../usr/share/zoneinfo/America/Argentina/Buenos_Aires"
      ),
      Some("America/Argentina/Buenos_Aires")
    )
    assertEquals(
      SystemTimeZone.zoneIdFromZoneinfoPath("/usr/share/zoneinfo/posix/UTC"),
      Some("UTC")
    )
    assertEquals(
      SystemTimeZone.zoneIdFromZoneinfoPath("/usr/share/zoneinfo/Etc/UTC"),
      Some("Etc/UTC")
    )
    assertEquals(SystemTimeZone.zoneIdFromZoneinfoPath("/etc/foo"), None)
    assertEquals(
      SystemTimeZone.zoneIdFromZoneinfoPath("/usr/share/zoneinfo/Nowhere/X"),
      None
    )
  }

  test("GMT offset IDs match the JDK format") {
    assertEquals(SystemTimeZone.gmtOffsetId(0), "UTC")
    assertEquals(SystemTimeZone.gmtOffsetId(3600), "GMT+01:00")
    assertEquals(SystemTimeZone.gmtOffsetId(-(3 * 3600 + 1800)), "GMT-03:30")
    assertEquals(SystemTimeZone.gmtOffsetId(5 * 3600 + 45 * 60), "GMT+05:45")
  }

  test("regular-file /etc/localtime is matched against zoneinfo") {
    val zoneinfo = java.nio.file.Paths.get("/usr/share/zoneinfo/Europe/Warsaw")
    assume(Files.isRegularFile(zoneinfo), "no system zoneinfo")
    val root = Files.createTempDirectory("zoneinfo")
    val area = Files.createDirectories(root.resolve("Europe"))
    Files.write(area.resolve("Warsaw"), Files.readAllBytes(zoneinfo))
    Files.write(root.resolve("posixrules"), Files.readAllBytes(zoneinfo))
    val copy = Files.createTempFile("localtime", "")
    Files.write(copy, Files.readAllBytes(zoneinfo))
    assertEquals(
      SystemTimeZone.localtimeFileMatch(copy.toString(), root.toString()),
      Some("Europe/Warsaw")
    )
  }

  test("installed default follows the detected zone and ZoneId.systemDefault") {
    val expected = SystemTimeZone.detect()
    assertEquals(TimeZone.getDefault().getID(), expected)
    assertEquals(ZoneId.systemDefault().getId(), expected)
    assertEquals(System.getProperty("user.timezone"), expected)
    val tz = System.getenv("TZ")
    if (tz != null) {
      SystemTimeZone.parseTz(tz).foreach(id => assertEquals(expected, id))
    }
  }

  test("ZoneId.systemDefault follows TimeZone.setDefault") {
    val saved = TimeZone.getDefault()
    try {
      TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
      assertEquals(ZoneId.systemDefault().getId(), "Asia/Tokyo")
    } finally TimeZone.setDefault(saved)
  }

  test("TimeZone.getTimeZone: custom GMT IDs are normalised like the JDK") {
    val plus8 = TimeZone.getTimeZone("GMT+8:00")
    assertEquals(plus8.getID(), "GMT+08:00")
    assertEquals(plus8.getRawOffset(), 8 * 3600000)
    assertEquals(TimeZone.getTimeZone("GMT-0530").getID(), "GMT-05:30")
    assertEquals(TimeZone.getTimeZone("GMT-0530").getRawOffset(), -(5 * 3600000 + 30 * 60000))
    assertEquals(TimeZone.getTimeZone("GMT+7").getID(), "GMT+07:00")
    assertEquals(TimeZone.getTimeZone("GMT-00:00").getID(), "GMT-00:00")
    assertEquals(TimeZone.getTimeZone("GMT+24:00").getID(), "GMT") // out of range -> fallback
  }

  test("TimeZone.getTimeZone: unknown IDs fall back to GMT") {
    for (id <- Seq("Mars/Olympus_Mons", "", "GMT+", "GMT+1:5", "+08:00")) {
      val tz = TimeZone.getTimeZone(id)
      assertEquals(tz.getID(), "GMT", id)
      assertEquals(tz.getRawOffset(), 0, id)
    }
  }

  test("TimeZone.getTimeZone: legacy short IDs keep their ID") {
    val pst = TimeZone.getTimeZone("PST")
    assertEquals(pst.getID(), "PST")
    assertEquals(pst.getRawOffset(), -8 * 3600000)
    assert(pst.useDaylightTime())
    assertEquals(pst.toZoneId().getId(), "America/Los_Angeles")
    val est = TimeZone.getTimeZone("EST")
    assertEquals(est.getRawOffset(), -5 * 3600000)
    assert(!est.useDaylightTime())
    assertEquals(est.toZoneId(), ZoneOffset.ofHours(-5))
  }

  test("TimeZone.getTimeZone(ZoneId) maps offsets to GMT IDs") {
    assertEquals(TimeZone.getTimeZone(ZoneOffset.ofHours(2)).getID(), "GMT+02:00")
    assertEquals(TimeZone.getTimeZone(ZoneOffset.UTC).getID(), "UTC")
    assertEquals(TimeZone.getTimeZone(ZoneId.of("Europe/Warsaw")).getID(), "Europe/Warsaw")
  }

  test("region zones observe daylight saving time") {
    val warsaw = TimeZone.getTimeZone("Europe/Warsaw")
    val winter = Instant.parse("2024-01-15T12:00:00Z").toEpochMilli()
    val summer = Instant.parse("2024-07-15T12:00:00Z").toEpochMilli()
    assertEquals(warsaw.getRawOffset(), 3600000)
    assertEquals(warsaw.getOffset(winter), 3600000)
    assertEquals(warsaw.getOffset(summer), 7200000)
    assert(!warsaw.inDaylightTime(new java.util.Date(winter)))
    assert(warsaw.inDaylightTime(new java.util.Date(summer)))
    assert(warsaw.useDaylightTime())
    assertEquals(warsaw.getDSTSavings(), 3600000)
    // era, year, month (0-based), day, day of week, millis of local standard time
    assertEquals(warsaw.getOffset(1, 2024, 6, 15, 2, 12 * 3600000), 7200000)
    assertEquals(warsaw.getOffset(1, 2024, 0, 15, 2, 12 * 3600000), 3600000)
    val tokyo = TimeZone.getTimeZone("Asia/Tokyo")
    assert(!tokyo.useDaylightTime())
    assertEquals(tokyo.getDSTSavings(), 0)
  }

  test("getDefault returns a copy; setDefault(null) re-detects") {
    val saved = TimeZone.getDefault()
    try {
      val d = TimeZone.getDefault()
      d.setID("Changed/Locally")
      assertNotEquals(TimeZone.getDefault().getID(), "Changed/Locally")
      TimeZone.setDefault(TimeZone.getTimeZone("GMT+8:00"))
      assertEquals(TimeZone.getDefault().getID(), "GMT+08:00")
      assertEquals(ZoneId.systemDefault(), ZoneId.of("GMT+08:00"))
      TimeZone.setDefault(null)
      assertEquals(TimeZone.getDefault().getID(), SystemTimeZone.detect())
    } finally TimeZone.setDefault(saved)
  }

  test("transitions before 1900 are ignored, as in the JDK's ZoneInfo") {
    // values from JDK 23 (java.util.TimeZone.getTimeZone("Europe/Warsaw").getOffset(...))
    val warsaw = TimeZone.getTimeZone("Europe/Warsaw")
    def at(s: String): Long = Instant.parse(s).toEpochMilli()
    assertEquals(warsaw.getOffset(at("1800-06-01T00:00:00Z")), 3600000)
    assertEquals(warsaw.getOffset(at("1899-12-31T00:00:00Z")), 3600000)
    assertEquals(warsaw.getOffset(at("1900-06-01T00:00:00Z")), 5040000) // Warsaw mean time +01:24
    assertEquals(warsaw.getOffset(at("1916-06-01T00:00:00Z")), 7200000)
    assert(!warsaw.inDaylightTime(new java.util.Date(at("1800-06-01T00:00:00Z"))))
    assertEquals(TimeZone.getTimeZone("America/New_York").getOffset(at("1800-06-01T00:00:00Z")), -18000000)
    assertEquals(TimeZone.getTimeZone("Asia/Kolkata").getOffset(at("1800-06-01T00:00:00Z")), 19800000)
  }
}
