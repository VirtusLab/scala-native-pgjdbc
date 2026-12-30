/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package org.virtuslab.jdbc.internal

import java.time.{DateTimeException, Instant, LocalDate, ZoneId, ZoneOffset}
import java.time.zone.ZoneRules
import java.util.{Date, TimeZone}

/** A `java.util.TimeZone` backed by java.time `ZoneRules`, the counterpart of the JDK's `sun.util.calendar.ZoneInfo`.
  * Every zone the driver and our `Calendar` work with is one of these ([[TimeZones.of]]).
  *
  * Scala Native: users get `java.util.TimeZone` from scala-java-time, whose `TimeZone` declares only `getRawOffset`
  * and whose `getTimeZone` keeps a fixed standard offset per zone (no daylight saving time). This class implements
  * the JDK's whole `TimeZone` API itself, so it works on top of either `TimeZone`: scala-java-time's in users' builds,
  * and the JDK-accurate copy our tests link (scala-native-jdbc-test-shims). scalac type-checks it against the JDK's
  * class, hence the `override`s.
  */
// TODO: fix upstream when proven correct (upstream-issues/README.md 7.1: scala-java-time's TimeZone)
@SerialVersionUID(2653134537216586139L)
final class RulesTimeZone(id: String, val rules: ZoneRules) extends TimeZone {
  setID(id)

  /** Added to every offset by `setRawOffset`, like ZoneInfo's `rawOffsetDiff`. */
  private var rawOffsetDiff: Int = 0

  private def millis(offset: ZoneOffset): Int = offset.getTotalSeconds() * 1000

  /** A fixed-offset zone (UTC, GMT+02:00): its offset is the standard offset, with no daylight saving time. */
  private val fixedOffset: Boolean = rules.isFixedOffset()

  /** The zone's standard offset when first asked for: like the JDK's ZoneInfo, whose raw offset is fixed when the
    * zone is loaded. Looked up once, not per call (`getRawOffset` runs several times per `Calendar.getTimeInMillis`,
    * and each lookup reads the clock and searches the zone's rules), and not in the constructor: the driver creates
    * zones per call for zones it is handed ([[TimeZones.of]]), and most never need it. `Int.MinValue` = not yet
    * known; recomputing it in a race gives the same value.
    */
  private var standardOffset: Int = Int.MinValue

  private def standard(): Int = {
    var s = standardOffset
    if (s == Int.MinValue) {
      s = millis(rules.getStandardOffset(Instant.now()))
      standardOffset = s
    }
    s
  }

  // Like the JDK's ZoneInfo, transitions before 1900 are ignored: earlier instants get the zone's
  // current standard offset and no daylight saving time (Europe/Warsaw in 1800 is +01:00, not LMT).
  override def getOffset(date: Long): Int =
    if (date < TimeZones.UTC1900) getRawOffset()
    else millis(rules.getOffset(Instant.ofEpochMilli(date))) + rawOffsetDiff

  override def getOffset(era: Int, year: Int, month: Int, day: Int, dayOfWeek: Int, milliseconds: Int): Int = {
    if (milliseconds < 0 || milliseconds >= 24 * 60 * 60 * 1000)
      throw new IllegalArgumentException()
    val y =
      if (era == 0) 1 - year // GregorianCalendar.BC
      else if (era == 1) year // GregorianCalendar.AD
      else throw new IllegalArgumentException()
    // Scala Native: the proleptic Gregorian calendar; the JDK switches to Julian before 1582-10-15
    val epochDay =
      try LocalDate.of(y, month + 1, day).toEpochDay()
      catch { case _: DateTimeException => throw new IllegalArgumentException() }
    // the arguments are local standard time
    val localStandard = epochDay * 86400000L + milliseconds
    val standard = millis(rules.getStandardOffset(Instant.ofEpochMilli(localStandard)))
    getOffset(localStandard - standard)
  }

  /** `offsetsAt(utc)` when the total offset at `utc` (`getOffset(utc)`) is already known: one rules lookup. */
  def offsetsAtWithTotal(utc: Long, total: Int): Long =
    if (fixedOffset || utc < TimeZones.UTC1900) TimeZones.packOffsets(getRawOffset(), 0)
    else {
      val standard = millis(rules.getStandardOffset(Instant.ofEpochMilli(utc))) + rawOffsetDiff
      TimeZones.packOffsets(standard, total - standard)
    }

  /** True if the zone has a single offset (`ZoneRules.isFixedOffset`). */
  def isFixedOffset(): Boolean = fixedOffset

  override def getRawOffset(): Int = standard() + rawOffsetDiff

  /** [standard offset, daylight saving] at the UTC instant `utc`, packed with `TimeZones.packOffsets`: the same values
    * as `getOffset(utc)` split by `ZoneRules.getDaylightSavings`, with one rules lookup of each kind on one Instant.
    */
  def offsetsAt(utc: Long): Long =
    if (fixedOffset || utc < TimeZones.UTC1900) TimeZones.packOffsets(getRawOffset(), 0) // pre-1900 rules are ignored
    else {
      val instant = Instant.ofEpochMilli(utc)
      val standard = millis(rules.getStandardOffset(instant))
      val total = millis(rules.getOffset(instant))
      TimeZones.packOffsets(standard + rawOffsetDiff, total - standard)
    }

  /** The UTC instant of the local wall time `wall` (local millis), as a lenient `Calendar` in this zone computes it: in
    * a gap with the offset before the transition, in an overlap as standard time (the later instant).
    */
  def wallToUtc(wall: Long): Long =
    if (fixedOffset) wall - getRawOffset()
    else {
      val wo = wallOffset(wall)
      val utc = wall - RulesTimeZone.wallOffsetOf(wo)
      // in a gap that is only an instant before the transition, whose offset applies
      if (RulesTimeZone.wallOffsetInGap(wo)) wall - getOffset(utc) else utc
    }

  /** The offset `o` with `wall - o` a UTC instant whose offsets apply to the local wall time `wall`, packed with
    * whether `wall` is in a gap (`RulesTimeZone.wallOffsetOf`, `wallOffsetInGap`). In a gap that instant is one just
    * before the transition, in an overlap one after it (standard time), otherwise `wall` at its valid offset. Outside a
    * gap `o` is also the zone's total offset at that instant; in a gap it is not.
    *
    * Scala Native: found with `getOffset(long)` probes only. `ZoneRules.getTransition(LocalDateTime)` gives the same
    * answer, but scala-java-time's `getOffsetInfo` returns from inside a closure, which throws, and on Scala Native
    * that cost about 80 µs per call (every `getDate`/`getTimestamp` with a calendar).
    */
  def wallOffset(wall: Long): Long = {
    // Offsets since 1900 lie within -12:00..+14:00, so every instant that can read `wall`, and the transition of any gap
    // or overlap around it, is between these two probes. Equal offsets there mean no transition in between (no tzdb
    // zone changes its offset and changes it back within these 28 hours), which settles nearly every wall time.
    val w = wall - rawOffsetDiff // setRawOffset moves the whole range
    val o1 = getOffset(w - RulesTimeZone.ProbeBefore)
    val o2 = getOffset(w + RulesTimeZone.ProbeAfter)
    if (o1 == o2) RulesTimeZone.packWallOffset(o1)
    else wallOffsetNearTransition(wall)
  }

  /** `wallOffset` when a transition may be near. It assumes no two transitions of a zone are under a day apart. */
  private def wallOffsetNearTransition(wall: Long): Long = {
    val raw = getRawOffset()
    val o1 = getOffset(wall - raw)
    // before 1900 ZoneInfo has no transitions: the zone's raw offset applies (see getOffset)
    if (wall - raw < TimeZones.UTC1900) return RulesTimeZone.packWallOffset(o1)
    // wall - o1 is the instant already probed when o1 == raw
    val o2 = if (o1 == raw) o1 else getOffset(wall - o1)
    val valid =
      if (o2 == o1) o1
      else {
        val o3 = getOffset(wall - o2)
        if (o3 == o2) o2
        else return RulesTimeZone.packWallGap(Math.max(o1, o2)) // gap: probes alternate; the earlier instant is before it
      }
    // overlap: the offset on the other side of a nearby transition is valid for this wall time too
    val before = getOffset(wall - valid - 86400000L)
    val after = getOffset(wall - valid + 86400000L)
    val other =
      if (before != valid && getOffset(wall - before) == before) before
      else if (after != valid && getOffset(wall - after) == after) after
      else return RulesTimeZone.packWallOffset(valid)
    RulesTimeZone.packWallOffset(Math.min(valid, other)) // overlap: the later instant is after the transition
  }

  override def setRawOffset(offsetMillis: Int): Unit =
    rawOffsetDiff += offsetMillis - getRawOffset()

  override def useDaylightTime(): Boolean = {
    val now = Instant.now()
    if (rules.isDaylightSavings(now)) true
    else {
      // DST is in use if a transition rule (or a transition in the next year) enters daylight time
      val next = rules.nextTransition(now)
      next != null &&
      next.getInstant().getEpochSecond() - now.getEpochSecond() < 366L * 86400L &&
      rules.isDaylightSavings(next.getInstant())
    }
  }

  override def getDSTSavings(): Int = {
    val now = Instant.now()
    if (rules.isDaylightSavings(now)) rules.getDaylightSavings(now).toMillis().toInt
    else if (useDaylightTime()) {
      val next = rules.nextTransition(now)
      rules.getDaylightSavings(next.getInstant()).toMillis().toInt
    } else 0
  }

  override def observesDaylightTime(): Boolean =
    useDaylightTime() || inDaylightTime(new Date())

  override def inDaylightTime(date: Date): Boolean = {
    if (date == null) throw new NullPointerException()
    val t = date.getTime()
    t >= TimeZones.UTC1900 && rules.isDaylightSavings(Instant.ofEpochMilli(t))
  }

  override def toZoneId(): ZoneId = TimeZones.toZoneId(getID())

  override def hasSameRules(other: TimeZone): Boolean = other match {
    case z: RulesTimeZone => rules == z.rules && rawOffsetDiff == z.rawOffsetDiff
    case null             => false
    // other zone classes through their rules too: scala-java-time's TimeZone has no useDaylightTime to compare
    case _ => hasSameRules(TimeZones.of(other))
  }

  override def equals(obj: Any): Boolean = obj match {
    case z: RulesTimeZone => getID() == z.getID() && hasSameRules(z)
    case _                => false
  }

  override def hashCode(): Int = getID().hashCode() ^ rules.hashCode() ^ rawOffsetDiff

  override def toString(): String =
    "sun.util.calendar.ZoneInfo[id=\"" + getID() + "\",offset=" + getRawOffset() +
      ",dstSavings=" + getDSTSavings() + ",useDaylight=" + useDaylightTime() + "]"
}

object RulesTimeZone {

  /** The probes of `wallOffset`: an hour more than the largest offsets on each side. */
  private final val ProbeBefore = 15 * 3600000L
  private final val ProbeAfter = 13 * 3600000L

  private inline def packWallOffset(offset: Int): Long = offset.toLong & 0xffffffffL
  private inline def packWallGap(offset: Int): Long = (1L << 32) | (offset.toLong & 0xffffffffL)

  /** The parts of `wallOffset`'s result. */
  inline def wallOffsetOf(packed: Long): Int = packed.toInt
  inline def wallOffsetInGap(packed: Long): Boolean = (packed >>> 32) != 0
}
