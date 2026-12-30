/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

import java.time.{Instant, ZoneId}
import java.util.{Calendar, GregorianCalendar, TimeZone}

import org.postgresql.jdbc.TimestampUtils
import org.virtuslab.jdbc.internal.{RulesTimeZone, TimeZones}

/** Local wall times to instants: `RulesTimeZone.wallToUtc`, and the driver's conversions that use it in place of
  * pgjdbc's `Calendar` code.
  */
class WallTimeTest extends munit.FunSuite {
  private val Hour = 3600000L
  private val Day = 24 * Hour
  private val End = Instant.parse("2100-01-01T00:00:00Z")

  /** One zone per distinct set of rules, all of tzdb. */
  private lazy val zones: Seq[RulesTimeZone] = {
    val seen = new java.util.HashSet[Any]()
    val out = Seq.newBuilder[RulesTimeZone]
    ZoneId.getAvailableZoneIds().toArray.map(_.toString).sorted.foreach { id =>
      val z = TimeZones.getTimeZone(id)
      if (!z.isFixedOffset() && seen.add(z.rules)) out += z
    }
    out.result()
  }

  /** The zone's changes of offset in 1900..2099: (instant, offset before, offset after), in milliseconds. */
  private def transitions(z: RulesTimeZone): Seq[(Long, Int, Int)] = {
    val out = Seq.newBuilder[(Long, Int, Int)]
    var t = z.rules.nextTransition(Instant.ofEpochMilli(TimeZones.UTC1900 + 2 * Day))
    while (t != null && t.getInstant().isBefore(End)) {
      out += ((t.toEpochSecond() * 1000, t.getOffsetBefore().getTotalSeconds() * 1000,
        t.getOffsetAfter().getTotalSeconds() * 1000))
      t = z.rules.nextTransition(t.getInstant())
    }
    out.result()
  }

  test("wallToUtc around every transition of every zone, 1900 to 2099") {
    assert(zones.size > 200, zones.size)
    var checked = 0
    zones.foreach { z =>
      val ts = transitions(z)
      ts.indices.foreach { i =>
        val (t, before, after) = ts(i)
        // half way to the neighbouring transitions at most, where they are close
        val from = if (i == 0) t - 40 * Hour else Math.max(t - 40 * Hour, (ts(i - 1)._1 + t) / 2)
        val to = if (i == ts.size - 1) t + 40 * Hour else Math.min(t + 40 * Hour, (ts(i + 1)._1 + t) / 2)
        val lo = t + Math.min(before, after)
        val hi = t + Math.max(before, after)
        def check(wall: Long): Unit =
          if (wall - before >= from && wall - after <= to) {
            val expected =
              if (wall < lo) wall - before
              else if (wall >= hi) wall - after
              else if (after > before) wall - before // gap: the offset before it
              else wall - after // overlap: the later instant
            val got = z.wallToUtc(wall)
            if (got != expected) fail(s"${z.getID()} transition ${Instant.ofEpochMilli(t)} wall $wall: $got, not $expected")
            checked += 1
          }
        Seq(lo, hi).foreach(e => Seq(-1L, 0L, 1L).foreach(d => check(e + d)))
        check((lo + hi) / 2)
        var h = -36L
        while (h <= 36) { check(t + h * Hour + 1234567L); h += 3 }
      }
    }
    assert(checked > 500000, checked)
  }

  test("wallToUtc of a zone moved by setRawOffset") {
    Seq(-20, -3, 5, 20).foreach { hours =>
      val z = TimeZones.getTimeZone("Europe/Warsaw")
      z.setRawOffset(z.getRawOffset() + hours * Hour.toInt)
      val base = TimeZones.getTimeZone("Europe/Warsaw")
      var wall = 1711843200000L // 2024-03-31, the day of the gap
      (0 until 96).foreach { i =>
        val w = wall + i * Hour / 2
        assertEquals(z.wallToUtc(w + hours * Hour), base.wallToUtc(w), s"$hours h, $w")
      }
    }
  }

  // pgjdbc's TimestampUtils.guessTimestamp, convertToDate and convertToTime for zones with rules, over Calendar
  private val calendar = new GregorianCalendar()
  private def viaCalendar(millis: Long, zone: TimeZone): Long = {
    val cal = calendar
    cal.setTimeZone(TimeZones.getTimeZone("UTC"))
    cal.setTimeInMillis(millis)
    val fields = Seq(Calendar.ERA, Calendar.YEAR, Calendar.MONTH, Calendar.DAY_OF_MONTH, Calendar.HOUR_OF_DAY,
      Calendar.MINUTE, Calendar.SECOND, Calendar.MILLISECOND).map(f => f -> cal.get(f))
    cal.setTimeZone(zone)
    fields.foreach { case (f, v) => cal.set(f, v) }
    cal.getTimeInMillis()
  }
  private def dateViaCalendar(millis: Long, zone: TimeZone): Long = {
    val cal = calendar
    cal.setTimeZone(zone)
    cal.setTimeInMillis(millis)
    Seq(Calendar.HOUR_OF_DAY, Calendar.MINUTE, Calendar.SECOND, Calendar.MILLISECOND).foreach(cal.set(_, 0))
    cal.getTimeInMillis()
  }
  private def timeViaCalendar(millis: Long, zone: TimeZone): Long = {
    val cal = calendar
    cal.setTimeZone(zone)
    cal.setTimeInMillis(millis)
    cal.set(Calendar.ERA, GregorianCalendar.AD)
    cal.set(Calendar.YEAR, 1970)
    cal.set(Calendar.MONTH, 0)
    cal.set(Calendar.DAY_OF_MONTH, 1)
    cal.getTimeInMillis()
  }

  test("the driver's conversions give what pgjdbc's Calendar code gives") {
    val utils = new TimestampUtils(false, () => TimeZones.getTimeZone("UTC"))
    val ids = Seq("Europe/Warsaw", "America/New_York", "Australia/Lord_Howe", "Pacific/Apia", "Pacific/Kwajalein",
      "Asia/Kolkata", "Europe/London", "Africa/Casablanca", "America/St_Johns", "Asia/Manila", "Etc/GMT+5")
    val random = new java.util.Random(42)
    ids.foreach { id =>
      val z = TimeZones.getTimeZone(id)
      val near = (if (z.isFixedOffset()) Nil else transitions(z)).flatMap { case (t, _, _) =>
        Seq(-Day, -Hour, -1L, 0L, 1L, Hour, Day).map(t + _)
      }
      // 1582-10-04/15 (the Gregorian cutover), 1900 (where ZoneInfo's rules start), the epoch
      val edges = Seq(-12219292800000L, TimeZones.UTC1900, 0L).flatMap(t => (-40 to 40).map(h => t + h * Hour + 7))
      val any = Seq.fill(2000)((random.nextDouble() * 20000 - 10000).toLong * 365 * Day / 2 + random.nextInt(Day.toInt))
      (near ++ edges ++ any).foreach { m =>
        def clue(what: String) = s"$what $id $m"
        assertEquals(z.wallToUtc(m), viaCalendar(m, z), clue("timestamp"))
        assertEquals(utils.convertToDate(m, z).getTime(), dateViaCalendar(m, z), clue("date"))
        assertEquals(utils.convertToTime(m, z).getTime(), timeViaCalendar(m, z), clue("time"))
      }
    }
  }
}
