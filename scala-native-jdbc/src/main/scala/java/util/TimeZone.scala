/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util

import java.text.DateFormatSymbols
import java.time.{DateTimeException, Instant, LocalDate, ZoneId, ZoneOffset}
import java.time.zone.{ZoneRules, ZoneRulesProvider}

import com.github.lolgab.jdbc.internal.SystemTimeZone

/** Scala Native: a JDK-shaped `java.util.TimeZone`.
  *
  * It shadows the scala-java-time class of the same name, which:
  *   - has a hard-coded `UTC` default that never consults the operating system;
  *   - throws `DateTimeException` for IDs `ZoneId.of` rejects (custom `GMT+8:00`, unknown IDs), where the
  *     JDK parses custom `GMT[+-]h[h][[:]mm]` IDs and falls back to `GMT`;
  *   - keeps only a fixed standard offset per zone, so daylight saving time is lost.
  *
  * Here, as in the JDK, a zone looked up by ID is backed by its tzdb rules (the JDK's `ZoneInfo`), and the
  * default zone is detected on first use ([[com.github.lolgab.jdbc.internal.SystemTimeZone]]).
  *
  * scala-java-time's own classes call `getDefault`, `getTimeZone(String)`, `getID` and `getDisplayName`,
  * which keep their signatures.
  */
// TODO: fix upstream when proven correct
@SerialVersionUID(3581463369166924961L)
abstract class TimeZone extends Serializable with Cloneable {

  private var ID: String = null

  def getOffset(era: Int, year: Int, month: Int, day: Int, dayOfWeek: Int, milliseconds: Int): Int

  def getOffset(date: Long): Int =
    if (inDaylightTime(new Date(date))) getRawOffset() + getDSTSavings()
    else getRawOffset()

  def setRawOffset(offsetMillis: Int): Unit

  def getRawOffset(): Int

  def getID(): String = ID

  def setID(ID: String): Unit = {
    if (ID == null) throw new NullPointerException()
    this.ID = ID
  }

  final def getDisplayName(): String =
    getDisplayName(false, TimeZone.LONG, Locale.getDefault(Locale.Category.DISPLAY))

  final def getDisplayName(locale: Locale): String =
    getDisplayName(false, TimeZone.LONG, locale)

  final def getDisplayName(daylight: Boolean, style: Int): String =
    getDisplayName(daylight, style, Locale.getDefault(Locale.Category.DISPLAY))

  // scala-java-time's implementation (zone strings from scala-java-locales), unchanged
  def getDisplayName(daylight: Boolean, style: Int, locale: Locale): String = {
    if (style != TimeZone.SHORT && style != TimeZone.LONG)
      throw new IllegalArgumentException(s"Illegal timezone style: $style")

    def atIndex(strs: Array[String], idx: Int): Option[String] =
      if (idx >= 0 && idx < strs.length) Option(strs(idx))
      else None

    val id = getID()
    def currentIdStrings(strs: Array[String]): Boolean =
      atIndex(strs, 0).contains(id)

    val zoneStrings = DateFormatSymbols.getInstance(locale).getZoneStrings
    val zoneName = zoneStrings.find(currentIdStrings).flatMap { strs =>
      (daylight, style) match {
        case (false, TimeZone.LONG)  => atIndex(strs, 1)
        case (false, TimeZone.SHORT) => atIndex(strs, 2)
        case (true, TimeZone.LONG)   => atIndex(strs, 3)
        case (true, TimeZone.SHORT)  => atIndex(strs, 4)
        case _                       => None
      }
    }

    zoneName.orElse {
      if (id.startsWith("GMT+") || id.startsWith("GMT-")) Some(id)
      else None
    }.orNull
  }

  def getDSTSavings(): Int = if (useDaylightTime()) 3600000 else 0

  def useDaylightTime(): Boolean

  def observesDaylightTime(): Boolean =
    useDaylightTime() || inDaylightTime(new Date())

  def inDaylightTime(date: Date): Boolean

  def toZoneId(): ZoneId = {
    val id = getID()
    // the JDK maps the three fixed-offset legacy IDs to their offsets (without sun.timezone.ids.oldmapping)
    id match {
      case "EST" => ZoneOffset.of("-05:00")
      case "MST" => ZoneOffset.of("-07:00")
      case "HST" => ZoneOffset.of("-10:00")
      case _     => ZoneId.of(id, ZoneId.SHORT_IDS)
    }
  }

  def hasSameRules(other: TimeZone): Boolean =
    other != null && getRawOffset() == other.getRawOffset() &&
      useDaylightTime() == other.useDaylightTime()

  override def clone(): AnyRef =
    try {
      val other = super.clone().asInstanceOf[TimeZone]
      other.ID = ID
      other
    } catch {
      case e: CloneNotSupportedException => throw new InternalError(e)
    }
}

object TimeZone {
  final val SHORT = 0
  final val LONG = 1

  private final val GMT_ID = "GMT"
  private final val GMT_ID_LENGTH = 3

  @volatile private var defaultTimeZone: TimeZone | Null = null

  def getTimeZone(ID: String): TimeZone = getTimeZone(ID, true)

  def getTimeZone(zoneId: ZoneId): TimeZone = {
    var tzid = zoneId.getId() // throws an NPE if null
    zoneId match {
      case zo: ZoneOffset =>
        val totalMillis = zo.getTotalSeconds() * 1000
        if (totalMillis == 0) ZoneInfo.fixed("UTC", 0)
        else ZoneInfo.fixed(GMT_ID + tzid, totalMillis)
      case _ =>
        val c = tzid.charAt(0)
        if (c == '+' || c == '-') tzid = GMT_ID + tzid
        else if (c == 'Z' && tzid.length() == 1) tzid = "UTC"
        getTimeZone(tzid, true)
    }
  }

  private def getTimeZone(ID: String, fallback: Boolean): TimeZone = {
    var tz: TimeZone | Null = ZoneInfo.lookup(ID)
    if (tz == null) {
      tz = parseCustomTimeZone(ID)
      if (tz == null && fallback) tz = ZoneInfo.fixed(GMT_ID, 0)
    }
    tz.asInstanceOf[TimeZone]
  }

  def getAvailableIDs(rawOffset: Int): Array[String] =
    getAvailableIDs().filter(id => getTimeZone(id).getRawOffset() == rawOffset)

  def getAvailableIDs(): Array[String] = {
    val ids = new ArrayList[String](ZoneRulesProvider.getAvailableZoneIds())
    ids.addAll(ZoneId.SHORT_IDS.keySet())
    ids.sort(null)
    ids.toArray(new Array[String](0))
  }

  /** Returns a clone of the default zone; the first call detects the system zone. */
  def getDefault(): TimeZone = getDefaultRef().clone().asInstanceOf[TimeZone]

  private[util] def getDefaultRef(): TimeZone = {
    val d = defaultTimeZone
    if (d != null) d
    else setDefaultZone()
  }

  private def setDefaultZone(): TimeZone = synchronized {
    val current = defaultTimeZone
    if (current != null) current
    else {
      val id = SystemTimeZone.detect()
      val tz = getTimeZone(id, false) match {
        case null => getTimeZone(GMT_ID)
        case t    => t
      }
      System.setProperty("user.timezone", tz.getID())
      defaultTimeZone = tz
      tz
    }
  }

  def setDefault(zone: TimeZone): Unit =
    defaultTimeZone = if (zone == null) null else zone.clone().asInstanceOf[TimeZone]

  /** Parses a custom time zone ID ("GMT[+-]hh[[:]mm]"), as the JDK does. Returns null if it is not one. */
  private def parseCustomTimeZone(id: String): TimeZone | Null = {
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
          ZoneInfo.fixed(if (negative) "GMT-00:00" else "GMT+00:00", 0)
        } else {
          val offset = if (negative) -gmtOffset else gmtOffset
          ZoneInfo.fixed(toCustomID(offset), offset)
        }
      }
    }
  }

  /** "GMT+hh:mm" for an offset in milliseconds (the JDK's `ZoneInfoFile.toCustomID`). */
  private def toCustomID(gmtOffset: Int): String = {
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

/** A zone backed by java.time `ZoneRules`, the counterpart of the JDK's `sun.util.calendar.ZoneInfo`. */
@SerialVersionUID(2653134537216586139L)
private[util] final class ZoneInfo(id: String, private[util] val rules: ZoneRules) extends TimeZone {
  setID(id)

  /** Added to every offset by `setRawOffset`, like ZoneInfo's `rawOffsetDiff`. */
  private var rawOffsetDiff: Int = 0

  private def millis(offset: ZoneOffset): Int = offset.getTotalSeconds() * 1000

  // Like the JDK's ZoneInfo, transitions before 1900 are ignored: earlier instants get the zone's
  // current standard offset and no daylight saving time (Europe/Warsaw in 1800 is +01:00, not LMT).
  override def getOffset(date: Long): Int =
    if (date < ZoneInfo.UTC1900) getRawOffset()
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

  /** The zone's standard offset when it was created: like the JDK's ZoneInfo, whose raw offset is fixed when the
    * zone is loaded. Scala Native: looked up once, not per call (`getRawOffset` runs several times per
    * `Calendar.getTimeInMillis`, and each lookup read the clock and searched the zone's rules).
    */
  private val standardOffset: Int = millis(rules.getStandardOffset(Instant.now()))

  /** `offsetsAt(utc)` when the total offset at `utc` (`getOffset(utc)`) is already known: one rules lookup. */
  private[util] def offsetsAtWithTotal(utc: Long, total: Int): Long =
    if (fixedOffset || utc < ZoneInfo.UTC1900) ZoneInfo.packOffsets(getRawOffset(), 0)
    else {
      val standard = millis(rules.getStandardOffset(Instant.ofEpochMilli(utc))) + rawOffsetDiff
      ZoneInfo.packOffsets(standard, total - standard)
    }

  /** A fixed-offset zone (UTC, GMT+02:00): its offset is the standard offset, with no daylight saving time. */
  private val fixedOffset: Boolean = rules.isFixedOffset()

  override def getRawOffset(): Int = standardOffset + rawOffsetDiff

  /** [standard offset, daylight saving] at the UTC instant `utc`, packed with `ZoneInfo.packOffsets`: the same values
    * as `getOffset(utc)` split by `ZoneRules.getDaylightSavings`, with one rules lookup of each kind on one Instant.
    */
  private[util] def offsetsAt(utc: Long): Long =
    if (fixedOffset || utc < ZoneInfo.UTC1900) ZoneInfo.packOffsets(getRawOffset(), 0) // pre-1900 rules are ignored
    else {
      val instant = Instant.ofEpochMilli(utc)
      val standard = millis(rules.getStandardOffset(instant))
      val total = millis(rules.getOffset(instant))
      ZoneInfo.packOffsets(standard + rawOffsetDiff, total - standard)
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

  override def inDaylightTime(date: Date): Boolean = {
    if (date == null) throw new NullPointerException()
    val t = date.getTime()
    t >= ZoneInfo.UTC1900 && rules.isDaylightSavings(Instant.ofEpochMilli(t))
  }

  override def hasSameRules(other: TimeZone): Boolean = other match {
    case z: ZoneInfo => rules == z.rules && rawOffsetDiff == z.rawOffsetDiff
    case null        => false
    case _           => super.hasSameRules(other)
  }

  override def equals(obj: Any): Boolean = obj match {
    case z: ZoneInfo => getID() == z.getID() && hasSameRules(z)
    case _           => false
  }

  override def hashCode(): Int = getID().hashCode() ^ rules.hashCode() ^ rawOffsetDiff

  override def toString(): String =
    getClass().getName() + "[id=\"" + getID() + "\",offset=" + getRawOffset() +
      ",dstSavings=" + getDSTSavings() + ",useDaylight=" + useDaylightTime() + "]"
}

private[util] object ZoneInfo {

  /** 1900-01-01T00:00:00Z; the JDK's ZoneInfo ignores earlier transitions. */
  final val UTC1900 = -2208988800000L

  /** [standard offset, daylight saving] in one Long, without allocating an array per lookup. */
  inline def packOffsets(standard: Int, dst: Int): Long = (standard.toLong << 32) | (dst.toLong & 0xffffffffL)
  inline def standardOf(offsets: Long): Int = (offsets >> 32).toInt
  inline def dstOf(offsets: Long): Int = offsets.toInt

  def fixed(id: String, offsetMillis: Int): ZoneInfo =
    new ZoneInfo(id, ZoneOffset.ofTotalSeconds(offsetMillis / 1000).getRules())

  /** A tzdb zone or a legacy short ID; null if the ID names neither. */
  def lookup(id: String): ZoneInfo | Null = {
    if (id == null) throw new NullPointerException()
    if (ZoneRulesProvider.getAvailableZoneIds().contains(id))
      new ZoneInfo(id, ZoneRulesProvider.getRules(id, false))
    else if (id == "UTC" || id == "GMT")
      fixed(id, 0) // tzdb is optional on Scala Native; the JDK always knows these two
    else if (ZoneId.SHORT_IDS.containsKey(id))
      new ZoneInfo(id, ZoneId.of(ZoneId.SHORT_IDS.get(id)).getRules())
    else null
  }
}
