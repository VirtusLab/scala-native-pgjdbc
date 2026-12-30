/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package org.virtuslab.jdbc.internal

import java.time.{DateTimeException, ZoneId, ZoneOffset}
import java.time.zone.ZoneRulesProvider
import java.util.TimeZone

/** Scala Native: the JDK's `java.util.TimeZone` lookups, for code that must work with either `TimeZone`.
  *
  * Users' builds get `java.util.TimeZone` from scala-java-time. That class (2.7.0):
  *   - declares only `getRawOffset`: no `getOffset(long)`, `inDaylightTime`, `useDaylightTime`, `getDSTSavings`;
  *   - `getTimeZone` keeps only a zone's standard offset (no daylight saving time) and throws for IDs `ZoneId.of`
  *     rejects, such as the JDK's custom `GMT+8:00`; the JDK parses those and falls back to `GMT`;
  *   - on Scala Native, `getDefault` is `UTC` until the application calls `setDefault`.
  *
  * The driver and our `Calendar` therefore never call those methods. They call [[getTimeZone]] here (the JDK's
  * lookup, returning a [[RulesTimeZone]]) and turn every zone they are handed into one with [[of]], which finds a
  * scala-java-time zone's rules again by its ID. The default zone is whatever `TimeZone.getDefault()` returns, as in
  * the rest of the application (scala-java-time's `ZoneId.systemDefault()` is that zone too).
  *
  * Our tests link a JDK-accurate `java.util.TimeZone` instead (scala-native-jdbc-test-shims), which builds its zones
  * here too.
  */
// TODO: fix upstream when proven correct (upstream-issues/README.md 7.1: scala-java-time's TimeZone)
object TimeZones {

  private final val GMT_ID = "GMT"
  private final val GMT_ID_LENGTH = 3

  /** 1900-01-01T00:00:00Z; the JDK's ZoneInfo ignores earlier transitions. */
  final val UTC1900 = -2208988800000L

  /** [standard offset, daylight saving] in one Long, without allocating an array per lookup. */
  inline def packOffsets(standard: Int, dst: Int): Long = (standard.toLong << 32) | (dst.toLong & 0xffffffffL)
  inline def standardOf(offsets: Long): Int = (offsets >> 32).toInt
  inline def dstOf(offsets: Long): Int = offsets.toInt

  /** `zone` as a [[RulesTimeZone]]: itself if it is one, else the zone its ID names (a custom `GMT+hh:mm` ID is
    * parsed), else a fixed zone with its raw offset.
    *
    * scala-java-time's `TimeZone.getTimeZone("Europe/Warsaw")` keeps the ID, so the daylight saving time it drops
    * comes back here. Unlike the JDK, a `SimpleTimeZone` whose ID names a tzdb zone gets that zone's rules, not
    * its own raw offset: scala-java-time's zones are all `SimpleTimeZone`s, so the two cannot be told apart.
    */
  def of(zone: TimeZone): RulesTimeZone = zone match {
    case r: RulesTimeZone => r
    case null             => throw new NullPointerException()
    case _ =>
      val id = zone.getID()
      if (id == null) fixed(GMT_ID, zone.getRawOffset())
      else
        lookupOrCustom(id) match {
          case null              => fixed(id, zone.getRawOffset())
          case r: RulesTimeZone => r
        }
  }

  /** The JDK's `TimeZone.getTimeZone(String)`: a tzdb zone, a legacy short ID or a custom `GMT[+-]h[h][[:]mm]` ID;
    * anything else is `GMT`.
    */
  def getTimeZone(id: String): RulesTimeZone = lookupOrCustom(id) match {
    case null              => fixed(GMT_ID, 0)
    case r: RulesTimeZone => r
  }

  /** The JDK's `TimeZone.getTimeZone(ZoneId)`. */
  def getTimeZone(zoneId: ZoneId): RulesTimeZone = {
    var tzid = zoneId.getId() // throws an NPE if null
    zoneId match {
      case zo: ZoneOffset =>
        val totalMillis = zo.getTotalSeconds() * 1000
        if (totalMillis == 0) fixed("UTC", 0)
        else fixed(GMT_ID + tzid, totalMillis)
      case _ =>
        val c = tzid.charAt(0)
        if (c == '+' || c == '-') tzid = GMT_ID + tzid
        else if (c == 'Z' && tzid.length() == 1) tzid = "UTC"
        getTimeZone(tzid)
    }
  }

  /** The zone `getTimeZone(id)` gives, or null where the JDK would fall back to `GMT`. */
  def lookupOrCustom(id: String): RulesTimeZone | Null = {
    if (id == null) throw new NullPointerException()
    // custom IDs first: tzdb has no GMT+... IDs, and a lookup miss costs an exception
    if (id.startsWith("GMT+") || id.startsWith("GMT-")) parseCustomTimeZone(id)
    else lookup(id)
  }

  /** The system's zone, detected the way the JVM does ([[SystemTimeZone]]); `GMT` if it names no known zone. */
  def systemDefault(): RulesTimeZone = lookupOrCustom(SystemTimeZone.detect()) match {
    case null              => getTimeZone(GMT_ID)
    case r: RulesTimeZone => r
  }

  /** The JDK's `TimeZone.toZoneId()` for a zone ID. */
  def toZoneId(id: String): ZoneId =
    // the JDK maps the three fixed-offset legacy IDs to their offsets (without sun.timezone.ids.oldmapping)
    id match {
      case "EST" => ZoneOffset.of("-05:00")
      case "MST" => ZoneOffset.of("-07:00")
      case "HST" => ZoneOffset.of("-10:00")
      case _     => ZoneId.of(id, ZoneId.SHORT_IDS)
    }

  def fixed(id: String, offsetMillis: Int): RulesTimeZone =
    new RulesTimeZone(id, ZoneOffset.ofTotalSeconds(offsetMillis / 1000).getRules())

  /** A tzdb zone or a legacy short ID; null if the ID names neither. */
  private def lookup(id: String): RulesTimeZone | Null = {
    val rules =
      try ZoneRulesProvider.getRules(id, false)
      catch { case _: DateTimeException => null }
    if (rules != null) new RulesTimeZone(id, rules)
    else if (id == "UTC" || id == GMT_ID) fixed(id, 0) // tzdb is optional on Scala Native; the JDK always knows these
    else if (ZoneId.SHORT_IDS.containsKey(id)) new RulesTimeZone(id, ZoneId.of(ZoneId.SHORT_IDS.get(id)).getRules())
    else null
  }

  /** Parses a custom time zone ID ("GMT[+-]hh[[:]mm]"), as the JDK does. Returns null if it is not one. */
  private def parseCustomTimeZone(id: String): RulesTimeZone | Null = {
    val length = id.length()
    if (length < GMT_ID_LENGTH + 2 || id.indexOf(GMT_ID) != 0) null
    else {
      var index = GMT_ID_LENGTH
      var negative = false
      var c = id.charAt(index)
      index += 1
      if (c == '-') negative = true
      else if (c != '+') return null

      var hours = 0
      var num = 0
      var countDelim = 0
      var len = 0
      while (index < length) {
        c = id.charAt(index)
        index += 1
        if (c == ':') {
          if (countDelim > 0) return null
          if (len > 2) return null
          hours = num
          countDelim += 1
          num = 0
          len = 0
        } else {
          if (c < '0' || c > '9') return null
          num = num * 10 + (c - '0')
          len += 1
        }
      }
      if (countDelim == 0) {
        if (len <= 2) {
          hours = num
          num = 0
        } else {
          hours = num / 100
          num %= 100
        }
      } else if (len != 2) {
        return null
      }
      if (hours > 23 || num > 59) null
      else {
        val gmtOffset = (hours * 60 + num) * 60 * 1000
        if (gmtOffset == 0) {
          fixed(if (negative) "GMT-00:00" else "GMT+00:00", 0)
        } else {
          val offset = if (negative) -gmtOffset else gmtOffset
          fixed(toCustomID(offset), offset)
        }
      }
    }
  }

  /** "GMT+hh:mm" for an offset in milliseconds (the JDK's `ZoneInfoFile.toCustomID`). */
  def toCustomID(gmtOffset: Int): String = {
    var offset = gmtOffset / 60000
    val sign = if (offset >= 0) '+' else { offset = -offset; '-' }
    val hh = offset / 60
    val mm = offset % 60
    val buf = new java.lang.StringBuilder("GMT")
    buf.append(sign)
    if (hh < 10) buf.append('0')
    buf.append(hh).append(':')
    if (mm < 10) buf.append('0')
    buf.append(mm)
    buf.toString()
  }
}
