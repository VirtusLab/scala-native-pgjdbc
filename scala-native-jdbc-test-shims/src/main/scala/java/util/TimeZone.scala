/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util

import java.text.DateFormatSymbols
import java.time.ZoneId
import java.time.zone.ZoneRulesProvider

import org.virtuslab.jdbc.internal.TimeZones

/** Scala Native, tests only: a JDK-accurate `java.util.TimeZone`.
  *
  * The published modules leave `java.util.TimeZone` to scala-java-time, which users' builds bring anyway (see
  * org.virtuslab.jdbc.internal.TimeZones for what it lacks and how the driver copes). Our tests use the JDK's API
  * directly (custom `GMT+8:00` IDs, `getOffset(long)`, a default detected from the system), so they link this copy:
  * scala-native-jdbc-test-shims is an internal dependency of the test projects and comes before scala-java-time on
  * their classpath. Zones are the driver's own [[org.virtuslab.jdbc.internal.RulesTimeZone]]s.
  *
  * scala-java-time's own classes call `getDefault`, `getTimeZone(String)`, `getID` and `getDisplayName`,
  * which keep their signatures.
  */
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

  def toZoneId(): ZoneId = TimeZones.toZoneId(getID())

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

  @volatile private var defaultTimeZone: TimeZone | Null = null

  def getTimeZone(ID: String): TimeZone = TimeZones.getTimeZone(ID)

  def getTimeZone(zoneId: ZoneId): TimeZone = TimeZones.getTimeZone(zoneId)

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

  private def getDefaultRef(): TimeZone = {
    val d = defaultTimeZone
    if (d != null) d
    else setDefaultZone()
  }

  private def setDefaultZone(): TimeZone = synchronized {
    val current = defaultTimeZone
    if (current != null) current
    else {
      val tz = TimeZones.systemDefault()
      System.setProperty("user.timezone", tz.getID())
      defaultTimeZone = tz
      tz
    }
  }

  def setDefault(zone: TimeZone): Unit =
    defaultTimeZone = if (zone == null) null else zone.clone().asInstanceOf[TimeZone]
}
