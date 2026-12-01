/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util

import java.time.{Instant, LocalDateTime, ZoneOffset, ZonedDateTime}
import java.time.temporal.ChronoField
import java.time.zone.ZoneRules

// Scala Native: Calendar and GregorianCalendar live in one file on purpose. scalac also sees the JDK's
// java.util classes on its boot classpath, and they shadow already compiled shim classes: an incremental
// build that recompiled only one of the two classes would type-check it against the JDK's version of the
// other (e.g. the JDK Calendar's `boolean[] isSet` field). Compiling them together always binds to the shim.

/** Scala Native: a JDK-compatible `java.util.Calendar`.
  *
  * Scala Native's javalib has no `Calendar`/`GregorianCalendar`, so this module provides them. The behaviour
  * follows the JDK's documented contract (and was checked against a JDK by differential testing), including:
  *   - the field state machine: per-field set stamps, "most recently set wins" field resolution, lazy
  *     recomputation of the time and of the fields, partially normalized fields after `getTimeInMillis()`;
  *   - lenient and non-lenient field validation (`IllegalArgumentException` with the JDK's messages);
  *   - locale-dependent week data (`firstDayOfWeek`, `minimalDaysInFirstWeek`, CLDR values);
  *   - `equals`/`hashCode`/`compareTo`/`clone`/`toString` contracts.
  *
  * The calendar arithmetic lives in [[GregorianCalendar]], the only concrete implementation:
  * `getInstance` always returns one (the JDK would return a `BuddhistCalendar` or `JapaneseImperialCalendar`
  * for `th_TH`/`ja_JP_JP` locales, which are not provided).
  *
  * Not provided: `getDisplayName`/`getDisplayNames` (no localized field names), `Calendar.Builder`,
  * `getAvailableLocales`/`getAvailableCalendarTypes`, Java serialization of the field state.
  */
@SerialVersionUID(-1807547505821590642L)
abstract class Calendar protected (private var zone: TimeZone, aLocale: Locale)
    extends Serializable
    with Cloneable
    with Comparable[Calendar] {
  import Calendar._

  /** The calendar field values (`fields(f)` is meaningful only when the field is set or computed). */
  protected var fields: Array[Int] = new Array[Int](FIELD_COUNT)

  /** The current time in UTC milliseconds from the epoch, valid when `isTimeSet`. */
  protected var time: Long = 0L

  /** True if `time` is valid; becomes false when a field is set. */
  protected var isTimeSet: Boolean = false

  /** True if `fields` are in sync with `time`. */
  protected var areFieldsSet: Boolean = false

  /** True if every field is set (as opposed to only the fields that were set by the user). */
  @transient private[util] var areAllFieldsSet: Boolean = false

  /** Per-field set state: [[Calendar.UNSET]], [[Calendar.COMPUTED]] or a user stamp (the higher, the more recent). */
  @transient private var stamp: Array[Int] = new Array[Int](FIELD_COUNT)

  private var nextStamp: Int = MINIMUM_USER_STAMP

  private var lenient: Boolean = true

  private var firstDayOfWeek: Int = SUNDAY

  private var minimalDaysInFirstWeek: Int = 1

  {
    val weekData = Calendar.weekData(aLocale)
    firstDayOfWeek = weekData._1
    minimalDaysInFirstWeek = weekData._2
  }

  protected def this() =
    this(TimeZone.getDefault(), Locale.getDefault(Locale.Category.FORMAT))

  // ---------------------------------------------------------------- abstract calendar system

  /** Converts the calendar field values in `fields` to `time`. */
  protected def computeTime(): Unit

  /** Converts `time` to calendar field values in `fields`. */
  protected def computeFields(): Unit

  def add(field: Int, amount: Int): Unit

  def roll(field: Int, up: Boolean): Unit

  def roll(field: Int, amount: Int): Unit = {
    var a = amount
    while (a > 0) { roll(field, true); a -= 1 }
    while (a < 0) { roll(field, false); a += 1 }
  }

  def getMinimum(field: Int): Int
  def getMaximum(field: Int): Int
  def getGreatestMinimum(field: Int): Int
  def getLeastMaximum(field: Int): Int

  // ---------------------------------------------------------------- time

  final def getTime(): Date = new Date(getTimeInMillis())

  final def setTime(date: Date): Unit = setTimeInMillis(date.getTime())

  def getTimeInMillis(): Long = {
    if (!isTimeSet) updateTime()
    time
  }

  def setTimeInMillis(millis: Long): Unit = {
    time = millis
    isTimeSet = true
    areFieldsSet = false
    computeFields()
    areAllFieldsSet = true
    areFieldsSet = true
  }

  final def toInstant(): Instant = Instant.ofEpochMilli(getTimeInMillis())

  private def updateTime(): Unit = {
    computeTime()
    // computeTime throws (and leaves isTimeSet false) when a non-lenient calendar has invalid fields
    isTimeSet = true
  }

  // ---------------------------------------------------------------- fields

  def get(field: Int): Int = {
    complete()
    internalGet(field)
  }

  protected final def internalGet(field: Int): Int = fields(field)

  private[util] final def internalSet(field: Int, value: Int): Unit = fields(field) = value

  def set(field: Int, value: Int): Unit = {
    // a partially normalized calendar computes all of its fields before any of them changes
    if (areFieldsSet && !areAllFieldsSet) computeFields()
    internalSet(field, value)
    isTimeSet = false
    areFieldsSet = false
    stamp(field) = nextStamp
    nextStamp += 1
    if (nextStamp == Int.MaxValue) adjustStamp()
  }

  final def set(year: Int, month: Int, date: Int): Unit = {
    set(YEAR, year)
    set(MONTH, month)
    set(DATE, date)
  }

  final def set(year: Int, month: Int, date: Int, hourOfDay: Int, minute: Int): Unit = {
    set(YEAR, year)
    set(MONTH, month)
    set(DATE, date)
    set(HOUR_OF_DAY, hourOfDay)
    set(MINUTE, minute)
  }

  final def set(year: Int, month: Int, date: Int, hourOfDay: Int, minute: Int, second: Int): Unit = {
    set(YEAR, year)
    set(MONTH, month)
    set(DATE, date)
    set(HOUR_OF_DAY, hourOfDay)
    set(MINUTE, minute)
    set(SECOND, second)
  }

  final def clear(): Unit = {
    var i = 0
    while (i < FIELD_COUNT) {
      fields(i) = 0
      stamp(i) = UNSET
      i += 1
    }
    areAllFieldsSet = false
    areFieldsSet = false
    isTimeSet = false
  }

  final def clear(field: Int): Unit = {
    fields(field) = 0
    stamp(field) = UNSET
    areAllFieldsSet = false
    areFieldsSet = false
    isTimeSet = false
  }

  final def isSet(field: Int): Boolean = stamp(field) != UNSET

  /** Fills in any unset fields: computes the time from the fields if needed, then all fields from the time. */
  protected def complete(): Unit = {
    if (!isTimeSet) updateTime()
    if (!areFieldsSet || !areAllFieldsSet) {
      computeFields()
      areAllFieldsSet = true
      areFieldsSet = true
    }
  }

  /** True if the field was set by `set` (not merely computed). */
  private[util] final def isExternallySet(field: Int): Boolean = stamp(field) >= MINIMUM_USER_STAMP

  /** Bit mask of the fields whose state is not UNSET. */
  private[util] final def getSetStateFields(): Int = {
    var mask = 0
    var i = 0
    while (i < FIELD_COUNT) {
      if (stamp(i) != UNSET) mask |= 1 << i
      i += 1
    }
    mask
  }

  /** Marks the fields in `mask` as computed (set, but not by the user). */
  private[util] final def setFieldsComputed(mask: Int): Unit = {
    if (mask == ALL_FIELDS) {
      var i = 0
      while (i < FIELD_COUNT) { stamp(i) = COMPUTED; i += 1 }
      areFieldsSet = true
      areAllFieldsSet = true
    } else {
      var i = 0
      while (i < FIELD_COUNT) {
        if ((mask & (1 << i)) != 0) stamp(i) = COMPUTED
        else if (areAllFieldsSet && stamp(i) == UNSET) areAllFieldsSet = false
        i += 1
      }
    }
  }

  /** Keeps only the fields in `mask` (normalized by `computeTime`); all other fields become unset. */
  private[util] final def setFieldsNormalized(mask: Int): Unit = {
    if (mask != ALL_FIELDS) {
      var i = 0
      while (i < FIELD_COUNT) {
        if ((mask & (1 << i)) == 0) {
          stamp(i) = UNSET
          fields(i) = 0
        }
        i += 1
      }
    }
    areFieldsSet = true
    areAllFieldsSet = false
  }

  private[util] final def isPartiallyNormalized(): Boolean = areFieldsSet && !areAllFieldsSet

  private[util] final def setUnnormalized(): Unit = {
    areFieldsSet = false
    areAllFieldsSet = false
  }

  private[util] final def isFieldSet(fieldMask: Int, field: Int): Boolean = (fieldMask & (1 << field)) != 0

  /** Selects the fields used to compute the time, following the JDK's resolution rules: among the date
    * field combinations, the one containing the most recently set field wins; likewise HOUR_OF_DAY vs
    * HOUR + AM_PM.
    */
  private[util] final def selectFields(): Int = {
    var fieldMask = YEAR_MASK
    if (stamp(ERA) != UNSET) fieldMask |= ERA_MASK

    val dowStamp = stamp(DAY_OF_WEEK)
    val monthStamp = stamp(MONTH)
    var domStamp = stamp(DAY_OF_MONTH)
    var womStamp = aggregateStamp(stamp(WEEK_OF_MONTH), dowStamp)
    var dowimStamp = aggregateStamp(stamp(DAY_OF_WEEK_IN_MONTH), dowStamp)
    val doyStamp = stamp(DAY_OF_YEAR)
    var woyStamp = aggregateStamp(stamp(WEEK_OF_YEAR), dowStamp)

    var bestStamp = domStamp
    if (womStamp > bestStamp) bestStamp = womStamp
    if (dowimStamp > bestStamp) bestStamp = dowimStamp
    if (doyStamp > bestStamp) bestStamp = doyStamp
    if (woyStamp > bestStamp) bestStamp = woyStamp

    if (bestStamp == UNSET) {
      // no complete combination: fall back to the fields that are set at all
      womStamp = stamp(WEEK_OF_MONTH)
      dowimStamp = Math.max(stamp(DAY_OF_WEEK_IN_MONTH), dowStamp)
      woyStamp = stamp(WEEK_OF_YEAR)
      bestStamp = Math.max(Math.max(womStamp, dowimStamp), woyStamp)
      if (bestStamp == UNSET) {
        domStamp = monthStamp
        bestStamp = monthStamp
      }
    }

    if (
      bestStamp == domStamp ||
      (bestStamp == womStamp && stamp(WEEK_OF_MONTH) >= stamp(WEEK_OF_YEAR)) ||
      (bestStamp == dowimStamp && stamp(DAY_OF_WEEK_IN_MONTH) >= stamp(WEEK_OF_YEAR))
    ) {
      fieldMask |= MONTH_MASK
      if (bestStamp == domStamp) fieldMask |= DAY_OF_MONTH_MASK
      else {
        if (dowStamp != UNSET) fieldMask |= DAY_OF_WEEK_MASK
        if (womStamp == dowimStamp) {
          // both WEEK_OF_MONTH and DAY_OF_WEEK_IN_MONTH qualify: the more recently set one wins
          if (stamp(WEEK_OF_MONTH) >= stamp(DAY_OF_WEEK_IN_MONTH)) fieldMask |= WEEK_OF_MONTH_MASK
          else fieldMask |= DAY_OF_WEEK_IN_MONTH_MASK
        } else if (bestStamp == womStamp) fieldMask |= WEEK_OF_MONTH_MASK
        else if (stamp(DAY_OF_WEEK_IN_MONTH) != UNSET) fieldMask |= DAY_OF_WEEK_IN_MONTH_MASK
      }
    } else if (bestStamp == doyStamp) fieldMask |= DAY_OF_YEAR_MASK
    else {
      if (dowStamp != UNSET) fieldMask |= DAY_OF_WEEK_MASK
      fieldMask |= WEEK_OF_YEAR_MASK
    }

    val hourOfDayStamp = stamp(HOUR_OF_DAY)
    val hourStamp = aggregateStamp(stamp(HOUR), stamp(AM_PM))
    var hourBest = if (hourStamp > hourOfDayStamp) hourStamp else hourOfDayStamp
    if (hourBest == UNSET) hourBest = Math.max(stamp(HOUR), stamp(AM_PM))
    if (hourBest != UNSET) {
      if (hourBest == hourOfDayStamp) fieldMask |= HOUR_OF_DAY_MASK
      else {
        fieldMask |= HOUR_MASK
        if (stamp(AM_PM) != UNSET) fieldMask |= AM_PM_MASK
      }
    }
    if (stamp(MINUTE) != UNSET) fieldMask |= MINUTE_MASK
    if (stamp(SECOND) != UNSET) fieldMask |= SECOND_MASK
    if (stamp(MILLISECOND) != UNSET) fieldMask |= MILLISECOND_MASK
    if (stamp(ZONE_OFFSET) >= MINIMUM_USER_STAMP) fieldMask |= ZONE_OFFSET_MASK
    if (stamp(DST_OFFSET) >= MINIMUM_USER_STAMP) fieldMask |= DST_OFFSET_MASK
    fieldMask
  }

  private def aggregateStamp(a: Int, b: Int): Int =
    if (a == UNSET || b == UNSET) UNSET else Math.max(a, b)

  /** Renumbers the user stamps from MINIMUM_USER_STAMP, keeping their order. */
  private def adjustStamp(): Unit = {
    val userStamps = stamp.filter(_ >= MINIMUM_USER_STAMP).distinct.sorted
    var i = 0
    while (i < FIELD_COUNT) {
      if (stamp(i) >= MINIMUM_USER_STAMP)
        stamp(i) = MINIMUM_USER_STAMP + java.util.Arrays.binarySearch(userStamps, stamp(i))
      i += 1
    }
    nextStamp = MINIMUM_USER_STAMP + userStamps.length
  }

  // ---------------------------------------------------------------- zone, leniency, week data

  def getTimeZone(): TimeZone = zone

  def setTimeZone(value: TimeZone): Unit = {
    zone = value
    // the fields are recomputed from the time in the new zone on the next get()
    areAllFieldsSet = false
    areFieldsSet = false
  }

  /** The zone without the defensive behaviour subclasses may add to getTimeZone(). */
  private[util] final def getZone(): TimeZone = zone

  def setLenient(lenient: Boolean): Unit = this.lenient = lenient

  def isLenient(): Boolean = lenient

  def setFirstDayOfWeek(value: Int): Unit = {
    if (firstDayOfWeek != value) {
      firstDayOfWeek = value
      invalidateWeekFields()
    }
  }

  def getFirstDayOfWeek(): Int = firstDayOfWeek

  def setMinimalDaysInFirstWeek(value: Int): Unit = {
    if (minimalDaysInFirstWeek != value) {
      minimalDaysInFirstWeek = value
      invalidateWeekFields()
    }
  }

  def getMinimalDaysInFirstWeek(): Int = minimalDaysInFirstWeek

  /** Recomputes computed WEEK_OF_MONTH/WEEK_OF_YEAR values after a change of the week definition. */
  private def invalidateWeekFields(): Unit = {
    if (stamp(WEEK_OF_MONTH) == COMPUTED || stamp(WEEK_OF_YEAR) == COMPUTED) {
      val cal = clone().asInstanceOf[Calendar]
      cal.setLenient(true)
      cal.clear(WEEK_OF_MONTH)
      cal.clear(WEEK_OF_YEAR)
      if (stamp(WEEK_OF_MONTH) == COMPUTED) fields(WEEK_OF_MONTH) = cal.get(WEEK_OF_MONTH)
      if (stamp(WEEK_OF_YEAR) == COMPUTED) fields(WEEK_OF_YEAR) = cal.get(WEEK_OF_YEAR)
    }
  }

  def isWeekDateSupported(): Boolean = false

  def getWeekYear(): Int = throw new UnsupportedOperationException()

  def setWeekDate(weekYear: Int, weekOfYear: Int, dayOfWeek: Int): Unit =
    throw new UnsupportedOperationException()

  def getWeeksInWeekYear(): Int = throw new UnsupportedOperationException()

  def getCalendarType(): String = getClass().getName()

  // ---------------------------------------------------------------- actual limits

  def getActualMinimum(field: Int): Int = {
    var fieldValue = getGreatestMinimum(field)
    val endValue = getMinimum(field)
    if (fieldValue == endValue) fieldValue
    else {
      val work = clone().asInstanceOf[Calendar]
      work.setLenient(true)
      var result = fieldValue
      var continue = true
      while (continue) {
        work.set(field, fieldValue)
        if (work.get(field) != fieldValue) continue = false
        else {
          result = fieldValue
          fieldValue -= 1
          continue = fieldValue >= endValue
        }
      }
      result
    }
  }

  def getActualMaximum(field: Int): Int = {
    var fieldValue = getLeastMaximum(field)
    val endValue = getMaximum(field)
    if (fieldValue == endValue) fieldValue
    else {
      val work = clone().asInstanceOf[Calendar]
      work.setLenient(true)
      // week fields are counted from the first day of the week
      if (field == WEEK_OF_YEAR || field == WEEK_OF_MONTH) work.set(DAY_OF_WEEK, firstDayOfWeek)
      var result = fieldValue
      var continue = true
      while (continue) {
        work.set(field, fieldValue)
        if (work.get(field) != fieldValue) continue = false
        else {
          result = fieldValue
          fieldValue += 1
          continue = fieldValue <= endValue
        }
      }
      result
    }
  }

  // ---------------------------------------------------------------- comparison, identity

  override def equals(obj: Any): Boolean = obj match {
    case that: Calendar if that eq this => true
    case that: Calendar =>
      try {
        Calendar.getMillisOf(this) == Calendar.getMillisOf(that) &&
        lenient == that.lenient &&
        firstDayOfWeek == that.firstDayOfWeek &&
        minimalDaysInFirstWeek == that.minimalDaysInFirstWeek &&
        zone.equals(that.getTimeZone())
      } catch { case _: Exception => false }
    case _ => false
  }

  override def hashCode(): Int = {
    val otherItems = (if (lenient) 1 else 0) | (firstDayOfWeek << 1) |
      (minimalDaysInFirstWeek << 4) | (zone.hashCode() << 7)
    val t = Calendar.getMillisOf(this)
    t.toInt ^ (t >> 32).toInt ^ otherItems
  }

  def before(when: Any): Boolean = when match {
    case c: Calendar => compareTo(c) < 0
    case _           => false
  }

  def after(when: Any): Boolean = when match {
    case c: Calendar => compareTo(c) > 0
    case _           => false
  }

  override def compareTo(anotherCalendar: Calendar): Int =
    java.lang.Long.compare(Calendar.getMillisOf(this), Calendar.getMillisOf(anotherCalendar))

  override def clone(): AnyRef =
    try {
      val other = super.clone().asInstanceOf[Calendar]
      other.fields = fields.clone()
      other.stamp = stamp.clone()
      other.zone = zone.clone().asInstanceOf[TimeZone]
      other
    } catch {
      case e: CloneNotSupportedException => throw new InternalError(e)
    }

  override def toString(): String = {
    val buffer = new java.lang.StringBuilder(800)
    buffer.append(getClass().getName()).append('[')
    appendValue(buffer, "time", isTimeSet, time)
    buffer.append(",areFieldsSet=").append(areFieldsSet)
    buffer.append(",areAllFieldsSet=").append(areAllFieldsSet)
    buffer.append(",lenient=").append(lenient)
    buffer.append(",zone=").append(zone)
    appendValue(buffer, ",firstDayOfWeek", true, firstDayOfWeek.toLong)
    appendValue(buffer, ",minimalDaysInFirstWeek", true, minimalDaysInFirstWeek.toLong)
    var i = 0
    while (i < FIELD_COUNT) {
      buffer.append(',')
      appendValue(buffer, FIELD_NAME(i), isSet(i), fields(i).toLong)
      i += 1
    }
    buffer.append(']')
    buffer.toString()
  }

  private def appendValue(sb: java.lang.StringBuilder, item: String, valid: Boolean, value: Long): Unit = {
    sb.append(item).append('=')
    if (valid) sb.append(value) else sb.append('?')
  }
}

object Calendar {
  final val ERA = 0
  final val YEAR = 1
  final val MONTH = 2
  final val WEEK_OF_YEAR = 3
  final val WEEK_OF_MONTH = 4
  final val DATE = 5
  final val DAY_OF_MONTH = 5
  final val DAY_OF_YEAR = 6
  final val DAY_OF_WEEK = 7
  final val DAY_OF_WEEK_IN_MONTH = 8
  final val AM_PM = 9
  final val HOUR = 10
  final val HOUR_OF_DAY = 11
  final val MINUTE = 12
  final val SECOND = 13
  final val MILLISECOND = 14
  final val ZONE_OFFSET = 15
  final val DST_OFFSET = 16
  final val FIELD_COUNT = 17

  final val SUNDAY = 1
  final val MONDAY = 2
  final val TUESDAY = 3
  final val WEDNESDAY = 4
  final val THURSDAY = 5
  final val FRIDAY = 6
  final val SATURDAY = 7

  final val JANUARY = 0
  final val FEBRUARY = 1
  final val MARCH = 2
  final val APRIL = 3
  final val MAY = 4
  final val JUNE = 5
  final val JULY = 6
  final val AUGUST = 7
  final val SEPTEMBER = 8
  final val OCTOBER = 9
  final val NOVEMBER = 10
  final val DECEMBER = 11
  final val UNDECIMBER = 12

  final val AM = 0
  final val PM = 1

  final val ALL_STYLES = 0
  final val SHORT = 1
  final val LONG = 2
  final val NARROW_FORMAT = 4
  final val NARROW_STANDALONE = NARROW_FORMAT | 0x8000
  final val SHORT_FORMAT = 1
  final val LONG_FORMAT = 2
  final val SHORT_STANDALONE = SHORT | 0x8000
  final val LONG_STANDALONE = LONG | 0x8000

  // field states
  private[util] final val UNSET = 0
  private[util] final val COMPUTED = 1
  private[util] final val MINIMUM_USER_STAMP = 2

  private[util] final val ALL_FIELDS = (1 << FIELD_COUNT) - 1

  private[util] final val ERA_MASK = 1 << ERA
  private[util] final val YEAR_MASK = 1 << YEAR
  private[util] final val MONTH_MASK = 1 << MONTH
  private[util] final val WEEK_OF_YEAR_MASK = 1 << WEEK_OF_YEAR
  private[util] final val WEEK_OF_MONTH_MASK = 1 << WEEK_OF_MONTH
  private[util] final val DAY_OF_MONTH_MASK = 1 << DAY_OF_MONTH
  private[util] final val DATE_MASK = DAY_OF_MONTH_MASK
  private[util] final val DAY_OF_YEAR_MASK = 1 << DAY_OF_YEAR
  private[util] final val DAY_OF_WEEK_MASK = 1 << DAY_OF_WEEK
  private[util] final val DAY_OF_WEEK_IN_MONTH_MASK = 1 << DAY_OF_WEEK_IN_MONTH
  private[util] final val AM_PM_MASK = 1 << AM_PM
  private[util] final val HOUR_MASK = 1 << HOUR
  private[util] final val HOUR_OF_DAY_MASK = 1 << HOUR_OF_DAY
  private[util] final val MINUTE_MASK = 1 << MINUTE
  private[util] final val SECOND_MASK = 1 << SECOND
  private[util] final val MILLISECOND_MASK = 1 << MILLISECOND
  private[util] final val ZONE_OFFSET_MASK = 1 << ZONE_OFFSET
  private[util] final val DST_OFFSET_MASK = 1 << DST_OFFSET

  private[util] val FIELD_NAME: Array[String] = Array(
    "ERA",
    "YEAR",
    "MONTH",
    "WEEK_OF_YEAR",
    "WEEK_OF_MONTH",
    "DAY_OF_MONTH",
    "DAY_OF_YEAR",
    "DAY_OF_WEEK",
    "DAY_OF_WEEK_IN_MONTH",
    "AM_PM",
    "HOUR",
    "HOUR_OF_DAY",
    "MINUTE",
    "SECOND",
    "MILLISECOND",
    "ZONE_OFFSET",
    "DST_OFFSET"
  )

  private[util] def getFieldName(field: Int): String = FIELD_NAME(field)

  def getInstance(): Calendar =
    new GregorianCalendar(TimeZone.getDefault(), Locale.getDefault(Locale.Category.FORMAT))

  def getInstance(zone: TimeZone): Calendar =
    new GregorianCalendar(zone, Locale.getDefault(Locale.Category.FORMAT))

  def getInstance(aLocale: Locale): Calendar =
    new GregorianCalendar(TimeZone.getDefault(), aLocale)

  def getInstance(zone: TimeZone, aLocale: Locale): Calendar =
    new GregorianCalendar(zone, aLocale)

  /** The calendar's time; a calendar whose time is not computed yet is cloned and computed leniently. */
  private def getMillisOf(calendar: Calendar): Long =
    if (calendar.isTimeSet) calendar.time
    else {
      val cal = calendar.clone().asInstanceOf[Calendar]
      cal.setLenient(true)
      cal.getTimeInMillis()
    }

  // CLDR week data (supplemental weekData), as the JDK's default CLDR locale provider reports it.
  private val sundayFirst: scala.collection.immutable.Set[String] = scala.collection.immutable.Set(
    "AG", "AS", "BD", "BR", "BS", "BT", "BW", "BZ", "CA", "CO", "DM", "DO", "ET", "GT", "GU", "HK",
    "HN", "ID", "IL", "IN", "JM", "JP", "KE", "KH", "KR", "LA", "MH", "MM", "MO", "MT", "MX", "MZ", "NI",
    "NP", "PA", "PE", "PH", "PK", "PR", "PT", "PY", "SA", "SG", "SV", "TH", "TT", "TW", "UM", "US", "VE",
    "VI", "WS", "YE", "ZA", "ZW"
  )
  private val saturdayFirst: scala.collection.immutable.Set[String] = scala.collection.immutable.Set(
    "AE", "AF", "BH", "DJ", "DZ", "EG", "IQ", "IR", "JO", "KW", "LY", "OM", "QA", "SD", "SY"
  )
  private val fridayFirst: scala.collection.immutable.Set[String] = scala.collection.immutable.Set("MV")
  private val minDays4: scala.collection.immutable.Set[String] = scala.collection.immutable.Set(
    "AD", "AN", "AT", "AX", "BE", "BG", "CH", "CZ", "DE", "DK", "EE", "ES", "FI", "FJ", "FO", "FR", "GB",
    "GF", "GG", "GI", "GP", "GR", "HU", "IE", "IM", "IS", "IT", "JE", "LI", "LT", "LU", "MC", "MQ", "NL",
    "NO", "PL", "PT", "RE", "RU", "SE", "SJ", "SK", "SM", "VA"
  )

  /** (firstDayOfWeek, minimalDaysInFirstWeek) for a locale; a locale without a country gets the JDK's
    * root-locale values (SUNDAY, 1).
    */
  private[util] def weekData(locale: Locale): (Int, Int) = {
    val country = if (locale == null) "" else locale.getCountry()
    if (country.isEmpty) (SUNDAY, 1)
    else {
      val first =
        if (sundayFirst.contains(country)) SUNDAY
        else if (saturdayFirst.contains(country)) SATURDAY
        else if (fridayFirst.contains(country)) FRIDAY
        else MONDAY
      (first, if (minDays4.contains(country)) 4 else 1)
    }
  }
}

/** Scala Native: a JDK-compatible `java.util.GregorianCalendar` (Scala Native's javalib has none).
  *
  * Like the JDK's, this is a hybrid calendar: Julian before the Gregorian cutover (by default
  * 1582-10-15T00:00Z, so 1582-10-04 is followed by 1582-10-15), proleptic Gregorian after it, with eras
  * (`BC` for years <= 0) and the JDK's field resolution, normalisation and leniency rules.
  *
  * Time zones follow the JDK's `ZoneInfo` handling:
  *   - instant -> fields: ZONE_OFFSET is the zone's standard offset at that instant and DST_OFFSET its
  *     daylight saving amount (from the zone's tzdb rules);
  *   - fields -> instant: a local time in a DST gap is read with the offset in force before the gap (so
  *     02:30 on a spring-forward night becomes 03:30 daylight time); a local time in an overlap is read with
  *     the offset after it (standard time); ZONE_OFFSET/DST_OFFSET set explicitly override the zone;
  *   - zones that are not tzdb-backed (`SimpleTimeZone`, user subclasses) go through `getRawOffset`,
  *     `getOffset(long)` and `inDaylightTime`, as the JDK does for non-`ZoneInfo` zones.
  *
  * As in the JDK's `ZoneInfo`, tzdb transitions before 1900 are ignored: earlier instants use the zone's
  * current standard offset and no daylight saving time.
  *
  * Differences from the JDK, all outside what pgjdbc relies on:
  *   - `getMaximum`/`getLeastMaximum` and friends always report the default-cutover values, also after
  *     `setGregorianChange` (the JDK adjusts them when the cutover is moved to before year 200);
  *   - `roll` inside the cutover year uses the ordinary-year algorithms.
  */
@SerialVersionUID(-8125100834729963327L)
class GregorianCalendar private (zone0: TimeZone, aLocale: Locale, setToNow: Boolean)
    extends Calendar(zone0, aLocale) {
  import Calendar._
  import GregorianCalendar._

  /** The cutover instant (UTC millis); the first Gregorian day starts at its date. */
  private var gregorianCutover: Long = DEFAULT_GREGORIAN_CUTOVER

  /** The fixed date (days since 0001-01-01 Gregorian = 1) of the first Gregorian day. */
  private var gregorianCutoverDate: Long = DEFAULT_CUTOVER_FIXED_DATE

  /** The Gregorian year of the cutover date. */
  private var gregorianCutoverYear: Int = 1582

  /** The Julian year of the last Julian date before the cutover. */
  private var gregorianCutoverYearJulian: Int = 1582

  /** The fixed date of the local date in `fields`, valid once the fields are computed. */
  @transient private var cachedFixedDate: Long = Long.MinValue

  /** Whether the last computed date was Gregorian (None before the first computation). */
  @transient private var lastCalendarGregorian: Option[Boolean] = None

  if (setToNow) setTimeInMillis(System.currentTimeMillis())

  def this() = this(TimeZone.getDefault(), Locale.getDefault(Locale.Category.FORMAT), true)

  def this(zone: TimeZone) = this(zone, Locale.getDefault(Locale.Category.FORMAT), true)

  def this(aLocale: Locale) = this(TimeZone.getDefault(), aLocale, true)

  def this(zone: TimeZone, aLocale: Locale) = this(zone, aLocale, true)

  def this(year: Int, month: Int, dayOfMonth: Int) = {
    this(TimeZone.getDefault(), Locale.getDefault(Locale.Category.FORMAT), false)
    initFields(year, month, dayOfMonth, 0, 0, 0, 0)
  }

  def this(year: Int, month: Int, dayOfMonth: Int, hourOfDay: Int, minute: Int) = {
    this(TimeZone.getDefault(), Locale.getDefault(Locale.Category.FORMAT), false)
    initFields(year, month, dayOfMonth, hourOfDay, minute, 0, 0)
  }

  def this(year: Int, month: Int, dayOfMonth: Int, hourOfDay: Int, minute: Int, second: Int) = {
    this(TimeZone.getDefault(), Locale.getDefault(Locale.Category.FORMAT), false)
    initFields(year, month, dayOfMonth, hourOfDay, minute, second, 0)
  }

  /** The JDK's field-constructor initialisation: the time is computed lazily from these fields. */
  private def initFields(
      year: Int,
      month: Int,
      dayOfMonth: Int,
      hourOfDay: Int,
      minute: Int,
      second: Int,
      millis: Int
  ): Unit = {
    set(YEAR, year)
    set(MONTH, month)
    set(DAY_OF_MONTH, dayOfMonth)
    // AM_PM and HOUR get COMPUTED stamps older than HOUR_OF_DAY's, so HOUR_OF_DAY wins
    if (hourOfDay >= 12 && hourOfDay <= 23) {
      internalSet(AM_PM, PM)
      internalSet(HOUR, hourOfDay - 12)
    } else internalSet(HOUR, hourOfDay)
    setFieldsComputed(HOUR_MASK | AM_PM_MASK)
    set(HOUR_OF_DAY, hourOfDay)
    set(MINUTE, minute)
    set(SECOND, second)
    internalSet(MILLISECOND, millis)
  }

  // ---------------------------------------------------------------- cutover

  def setGregorianChange(date: Date): Unit = {
    val cutoverTime = date.getTime()
    if (cutoverTime != gregorianCutover) {
      // fields must reflect the old cutover before it changes
      complete()
      setGregorianChange(cutoverTime)
    }
  }

  private def setGregorianChange(cutoverTime: Long): Unit = {
    gregorianCutover = cutoverTime
    gregorianCutoverDate = Math.floorDiv(cutoverTime, ONE_DAY) + EPOCH_OFFSET
    // Long.MaxValue means "pure Julian": the cutover date lies beyond every representable date
    if (cutoverTime == Long.MaxValue) gregorianCutoverDate += 1
    gregorianCutoverYear = gregorianYearFromFixed(gregorianCutoverDate)
    gregorianCutoverYearJulian = julianYearFromFixed(gregorianCutoverDate - 1)
    if (time < gregorianCutover) setUnnormalized()
  }

  final def getGregorianChange(): Date = new Date(gregorianCutover)

  def isLeapYear(year: Int): Boolean = {
    if ((year & 3) != 0) false
    else if (year > gregorianCutoverYear) (year % 100 != 0) || (year % 400 == 0)
    else if (year < gregorianCutoverYearJulian) true
    else {
      val gregorian =
        if (gregorianCutoverYear == gregorianCutoverYearJulian)
          // the cutover year follows the rule of the calendar its February belongs to
          dateFromFixed(gregorianCutoverDate, true).month < 3
        else year == gregorianCutoverYear
      if (gregorian) (year % 100 != 0) || (year % 400 == 0) else true
    }
  }

  private def isCutoverYear(normalizedYear: Int): Boolean = {
    val cutoverYear = if (lastCalendarGregorian.getOrElse(true)) gregorianCutoverYear else gregorianCutoverYearJulian
    normalizedYear == cutoverYear
  }

  /** Fixed date of the first day of the hybrid year `year` (normalized, i.e. 0 = 1 BC). */
  private def hybridJan1(year: Int): Long =
    if (year > gregorianCutoverYear) gregorianFixed(year, 1, 1)
    else if (year < gregorianCutoverYear) julianFixed(year, 1, 1)
    else if (gregorianCutoverYearJulian == gregorianCutoverYear) julianFixed(year, 1, 1)
    else gregorianCutoverDate

  /** Fixed date of the first day of the month of `fixedDate`, whose date is `d`. */
  private def getFixedDateMonth1(d: CalDate, fixedDate: Long): Long = {
    val cutover = dateFromFixed(gregorianCutoverDate, true)
    if (cutover.month == 1 && cutover.day == 1) fixedDate - d.day + 1
    else if (d.month == cutover.month) {
      val lastJulian = dateFromFixed(gregorianCutoverDate - 1, false)
      if (gregorianCutoverYear == gregorianCutoverYearJulian && cutover.month == lastJulian.month)
        julianFixed(d.year, d.month, 1)
      else gregorianCutoverDate
    } else fixedDate - d.day + 1
  }

  private def dateOfFixed(fixedDate: Long): CalDate =
    dateFromFixed(fixedDate, fixedDate >= gregorianCutoverDate)

  private def monthLength(month: Int, year: Int): Int =
    if (isLeapYear(year)) LEAP_MONTH_LENGTH(month) else MONTH_LENGTH(month)

  private def monthLength(month: Int): Int = {
    var year = internalGet(YEAR)
    if (internalGetEra() == BC) year = 1 - year
    monthLength(month, year)
  }

  private def internalGetEra(): Int = if (isSet(ERA)) internalGet(ERA) else AD

  // ---------------------------------------------------------------- limits

  override def getMinimum(field: Int): Int = MIN_VALUES(field)
  override def getMaximum(field: Int): Int = MAX_VALUES(field)
  override def getGreatestMinimum(field: Int): Int = MIN_VALUES(field)
  override def getLeastMaximum(field: Int): Int = LEAST_MAX_VALUES(field)

  /** A lenient clone with complete fields (throws for an invalid ERA, like the JDK). */
  private def getNormalizedCalendar(): GregorianCalendar = {
    val gc = clone().asInstanceOf[GregorianCalendar]
    gc.setLenient(true)
    gc.complete()
    gc
  }

  override def getActualMinimum(field: Int): Int =
    if (field == DAY_OF_MONTH) getNormalizedCalendar().superActualMinimum(field) else getMinimum(field)

  private def superActualMinimum(field: Int): Int = super.getActualMinimum(field)

  override def getActualMaximum(field: Int): Int = field match {
    case YEAR =>
      val gc = getNormalizedCalendar()
      val current = gc.yearOffsetInMillis()
      val limit = clone().asInstanceOf[GregorianCalendar]
      if (gc.internalGetEra() == AD) {
        limit.setTimeInMillis(Long.MaxValue)
        val value = limit.get(YEAR)
        if (current > limit.yearOffsetInMillis()) value - 1 else value
      } else {
        limit.setTimeInMillis(Long.MinValue)
        val value = limit.get(YEAR)
        if (current < limit.yearOffsetInMillis()) value - 1 else value
      }
    case DAY_OF_WEEK_IN_MONTH =>
      // the occurrences of this date's day of week in its month
      val gc = getNormalizedCalendar()
      val y = gc.normalizedYear()
      val month1 = gc.hybridMonth1(y, gc.internalGet(MONTH))
      val monthLen = gc.hybridMonth1(y, gc.internalGet(MONTH) + 1) - month1
      val ndays = monthLen - Math.floorMod(dayOfWeek(gc.cachedFixedDate) - dayOfWeek(month1), 7L)
      ((ndays + 6) / 7).toInt
    case DAY_OF_YEAR =>
      val gc = getNormalizedCalendar()
      val y = gc.normalizedYear()
      (gc.hybridJan1(y + 1) - gc.hybridJan1(y)).toInt
    case WEEK_OF_YEAR =>
      // the week of the last day of the year, unless that day is in week 1 of the next year
      val gc = getNormalizedCalendar()
      val y = gc.normalizedYear()
      val jan1 = gc.hybridJan1(y)
      val last = gc.hybridJan1(y + 1) - 1
      val w = gc.weekOfYear(last, y, jan1)
      if (w == 1) gc.weekOfYear(last - 7, y, jan1) else w
    case WEEK_OF_MONTH =>
      val gc = getNormalizedCalendar()
      if (!gc.isCutoverYear(gc.normalizedYear())) gc.superActualMaximum(field)
      else {
        // the JDK steps through the month by weeks from this date's day of week
        val y = gc.internalGet(YEAR)
        val m = gc.internalGet(MONTH)
        var value = 0
        while ({
          value = gc.get(WEEK_OF_MONTH)
          gc.add(WEEK_OF_MONTH, 1)
          gc.get(YEAR) == y && gc.get(MONTH) == m
        }) ()
        value
      }
    case MONTH | DAY_OF_MONTH =>
      getNormalizedCalendar().superActualMaximum(field)
    case _ =>
      if (field < 0 || field >= FIELD_COUNT) throw new ArrayIndexOutOfBoundsException(field)
      getMaximum(field)
  }

  private def superActualMaximum(field: Int): Int = super.getActualMaximum(field)

  /** Local milliseconds since the start of the (hybrid) year; fields must be complete. */
  private def yearOffsetInMillis(): Long = {
    var t = (internalGet(DAY_OF_YEAR) - 1).toLong * 24
    t += internalGet(HOUR_OF_DAY)
    t *= 60
    t += internalGet(MINUTE)
    t *= 60
    t += internalGet(SECOND)
    t *= 1000
    t + internalGet(MILLISECOND)
  }

  // ---------------------------------------------------------------- arithmetic

  override def add(field: Int, amount: Int): Unit = {
    if (amount != 0) {
      if (field < 0 || field >= ZONE_OFFSET) throw new IllegalArgumentException()
      complete()
      field match {
        case YEAR =>
          addYears(amount)
          pinDayOfMonth()
        case MONTH =>
          val month = internalGet(MONTH) + amount
          val yearAmount = if (month >= 0) month / 12 else (month + 1) / 12 - 1
          if (yearAmount != 0) addYears(yearAmount)
          set(MONTH, Math.floorMod(month, 12))
          pinDayOfMonth()
        case ERA =>
          set(ERA, Math.max(BC, Math.min(AD, internalGet(ERA) + amount)))
        case _ =>
          var delta = amount.toLong
          var timeOfDay = 0L
          field match {
            case HOUR | HOUR_OF_DAY                                  => delta *= ONE_HOUR
            case MINUTE                                              => delta *= ONE_MINUTE
            case SECOND                                              => delta *= ONE_SECOND
            case WEEK_OF_YEAR | WEEK_OF_MONTH | DAY_OF_WEEK_IN_MONTH => delta *= 7
            case AM_PM =>
              delta = amount / 2
              timeOfDay = 12 * (amount % 2)
            case _ => ()
          }
          if (field >= HOUR) setTimeInMillis(time + delta)
          else {
            // date fields keep the local time of day, even across DST changes
            var fd = cachedFixedDate
            timeOfDay += internalGet(HOUR_OF_DAY)
            timeOfDay *= 60
            timeOfDay += internalGet(MINUTE)
            timeOfDay *= 60
            timeOfDay += internalGet(SECOND)
            timeOfDay *= 1000
            timeOfDay += internalGet(MILLISECOND)
            if (timeOfDay >= ONE_DAY) {
              fd += 1
              timeOfDay -= ONE_DAY
            } else if (timeOfDay < 0) {
              fd -= 1
              timeOfDay += ONE_DAY
            }
            fd += delta
            var zoneOffset = internalGet(ZONE_OFFSET) + internalGet(DST_OFFSET)
            setTimeInMillis((fd - EPOCH_OFFSET) * ONE_DAY + timeOfDay - zoneOffset)
            zoneOffset -= internalGet(ZONE_OFFSET) + internalGet(DST_OFFSET)
            // the offset changed: shift back to the same wall time unless that changes the date
            if (zoneOffset != 0) {
              setTimeInMillis(time + zoneOffset)
              if (cachedFixedDate != fd) setTimeInMillis(time - zoneOffset)
            }
          }
      }
    }
  }

  /** Adds years to the (era-relative) YEAR, switching the era across year 1. */
  private def addYears(amount: Int): Unit = {
    var year = internalGet(YEAR)
    if (internalGetEra() == AD) {
      year += amount
      if (year > 0) set(YEAR, year)
      else {
        set(YEAR, 1 - year)
        set(ERA, BC)
      }
    } else {
      year -= amount
      if (year > 0) set(YEAR, year)
      else {
        set(YEAR, 1 - year)
        set(ERA, AD)
      }
    }
  }

  /** Clamps DAY_OF_MONTH to the length of the (new) month after a YEAR/MONTH change. */
  private def pinDayOfMonth(): Unit = {
    val year = internalGet(YEAR)
    val monthLen =
      if (year > gregorianCutoverYear || year < gregorianCutoverYearJulian) monthLength(internalGet(MONTH))
      else {
        // as the JDK: the month of the normalized (possibly overflowed) date
        getNormalizedCalendar().getActualMaximum(DAY_OF_MONTH)
      }
    if (internalGet(DAY_OF_MONTH) > monthLen) set(DAY_OF_MONTH, monthLen)
  }

  override def roll(field: Int, up: Boolean): Unit = roll(field, if (up) 1 else -1)

  override def roll(field: Int, amount: Int): Unit = {
    if (amount != 0) {
      if (field < 0 || field >= ZONE_OFFSET) throw new IllegalArgumentException()
      complete()
      var min = getMinimum(field)
      var max = getMaximum(field)
      var rollGeneric = true
      field match {
        case AM_PM | ERA | YEAR | MINUTE | SECOND | MILLISECOND => ()
        case HOUR | HOUR_OF_DAY =>
          val unit = max + 1
          val h = internalGet(field)
          val nh = Math.floorMod(h + amount, unit)
          time += ONE_HOUR * (nh - h)
          // the new local time in the zone (ZONE_OFFSET/DST_OFFSET fields do not apply here)
          var offsets = offsetsAt(getZone(), time)
          var local = localDateTime(time, ZoneInfo.standardOf(offsets) + ZoneInfo.dstOf(offsets))
          if (internalGet(DAY_OF_MONTH) != dateOfFixed(local(0)).day) {
            // a DST change moved the hour onto another day: keep the date, take the new hour
            val year = normalizedYear()
            val gregorian = lastCalendarGregorian.getOrElse(true)
            val fd =
              if (gregorian) gregorianFixed(year, internalGet(MONTH) + 1, internalGet(DAY_OF_MONTH))
              else julianFixed(year, internalGet(MONTH) + 1, internalGet(DAY_OF_MONTH))
            val wall = (fd - EPOCH_OFFSET) * ONE_DAY + local(1) + (if (field == HOUR) 12 * ONE_HOUR else 0L)
            offsets = offsetsByWall(getZone(), wall, Int.MinValue)
            time = wall - (ZoneInfo.standardOf(offsets) + ZoneInfo.dstOf(offsets))
            offsets = offsetsAt(getZone(), time)
            local = localDateTime(time, ZoneInfo.standardOf(offsets) + ZoneInfo.dstOf(offsets))
          }
          val hourOfDay = (local(1) / ONE_HOUR).toInt
          internalSet(field, hourOfDay % unit)
          if (field == HOUR) internalSet(HOUR_OF_DAY, hourOfDay)
          else {
            internalSet(AM_PM, hourOfDay / 12)
            internalSet(HOUR, hourOfDay % 12)
          }
          internalSet(ZONE_OFFSET, ZoneInfo.standardOf(offsets))
          internalSet(DST_OFFSET, ZoneInfo.dstOf(offsets))
          rollGeneric = false
        case MONTH =>
          val mon = Math.floorMod(internalGet(MONTH) + amount, 12)
          set(MONTH, mon)
          val monthLen = monthLength(mon)
          if (internalGet(DAY_OF_MONTH) > monthLen) set(DAY_OF_MONTH, monthLen)
          rollGeneric = false
        case WEEK_OF_YEAR =>
          val y = normalizedYear()
          max = getActualMaximum(WEEK_OF_YEAR)
          set(DAY_OF_WEEK, internalGet(DAY_OF_WEEK))
          var woy = internalGet(WEEK_OF_YEAR)
          var amt = amount
          val value = woy + amt
          val weekYearNormalized = getWeekYear()
          if (weekYearNormalized == y) {
            if (value > min && value < max) {
              set(WEEK_OF_YEAR, value)
              rollGeneric = false
            } else {
              var fd = cachedFixedDate
              val day1 = fd - (7 * (woy - min))
              if (dateOfFixed(day1).year != y) min += 1
              fd += 7 * (max - internalGet(WEEK_OF_YEAR))
              if (dateOfFixed(fd).year != y) max -= 1
            }
          } else if (weekYearNormalized > y) {
            if (amt < 0) amt += 1
            woy = max
          } else {
            if (amt > 0) amt -= woy - max
            woy = min
          }
          if (rollGeneric) {
            var rolled = getRolledValue(woy, amt, min, max)
            if (weekYearNormalized > y && rolled == min) {
              // week 1 of this year starts in the previous year when read with this day of week: skip it
              val probe = clone().asInstanceOf[GregorianCalendar]
              probe.setLenient(true)
              probe.set(DAY_OF_WEEK, internalGet(DAY_OF_WEEK))
              probe.set(WEEK_OF_YEAR, rolled)
              probe.complete()
              if (probe.normalizedYear() != y) rolled += 1
            }
            set(field, rolled)
            rollGeneric = false
          }
        case WEEK_OF_MONTH =>
          var dow = internalGet(DAY_OF_WEEK) - getFirstDayOfWeek()
          if (dow < 0) dow += 7
          val fd = cachedFixedDate
          val month1 = fd - internalGet(DAY_OF_MONTH) + 1
          val monthLen = monthLength(internalGet(MONTH))
          var monthDay1st = dayOfWeekOnOrBefore(month1 + 6, getFirstDayOfWeek())
          if ((monthDay1st - month1).toInt >= getMinimalDaysInFirstWeek()) monthDay1st -= 7
          max = getActualMaximum(field)
          val value = getRolledValue(internalGet(field), amount, 1, max) - 1
          var nfd = monthDay1st + value * 7 + dow
          if (nfd < month1) nfd = month1
          else if (nfd >= month1 + monthLen) nfd = month1 + monthLen - 1
          set(DAY_OF_MONTH, (nfd - month1).toInt + 1)
          rollGeneric = false
        case DAY_OF_MONTH =>
          max = monthLength(internalGet(MONTH))
        case DAY_OF_YEAR =>
          max = getActualMaximum(field)
        case DAY_OF_WEEK =>
          val weekOfYear = internalGet(WEEK_OF_YEAR)
          if (weekOfYear > 1 && weekOfYear < 52) {
            set(WEEK_OF_YEAR, weekOfYear)
            max = SATURDAY
          } else {
            val amt = amount % 7
            if (amt != 0) {
              var fd = cachedFixedDate
              val dowFirst = dayOfWeekOnOrBefore(fd, getFirstDayOfWeek())
              fd += amt
              if (fd < dowFirst) fd += 7
              else if (fd >= dowFirst + 7) fd -= 7
              val d = dateOfFixed(fd)
              set(ERA, if (d.year <= 0) BC else AD)
              set(if (d.year <= 0) 1 - d.year else d.year, d.month - 1, d.day)
            }
            rollGeneric = false
          }
        case DAY_OF_WEEK_IN_MONTH =>
          min = 1
          val dom = internalGet(DAY_OF_MONTH)
          val monthLen = monthLength(internalGet(MONTH))
          val lastDays = monthLen % 7
          max = monthLen / 7
          if ((dom - 1) % 7 < lastDays) max += 1
          set(DAY_OF_WEEK, internalGet(DAY_OF_WEEK))
        case _ => ()
      }
      if (rollGeneric) set(field, getRolledValue(internalGet(field), amount, min, max))
    }
  }

  private def normalizedYear(): Int =
    if (internalGetEra() == BC) 1 - internalGet(YEAR) else internalGet(YEAR)

  // ---------------------------------------------------------------- week dates

  override final def isWeekDateSupported(): Boolean = true

  override def getWeekYear(): Int = {
    var year = get(YEAR)
    if (internalGetEra() == BC) year = 1 - year
    val weekOfYear = internalGet(WEEK_OF_YEAR)
    if (internalGet(MONTH) == JANUARY) {
      if (weekOfYear >= 52) year -= 1
    } else if (weekOfYear == 1) year += 1
    year
  }

  override def setWeekDate(weekYear: Int, weekOfYear: Int, dayOfWeek: Int): Unit = {
    if (dayOfWeek < SUNDAY || dayOfWeek > SATURDAY)
      throw new IllegalArgumentException("invalid dayOfWeek: " + dayOfWeek)
    val gc = clone().asInstanceOf[GregorianCalendar]
    gc.setLenient(true)
    val era = gc.get(ERA)
    gc.clear()
    gc.setTimeZone(TimeZone.getTimeZone("GMT"))
    gc.set(ERA, era)
    gc.set(YEAR, weekYear)
    gc.set(WEEK_OF_YEAR, 1)
    gc.set(DAY_OF_WEEK, getFirstDayOfWeek())
    var days = dayOfWeek - getFirstDayOfWeek()
    if (days < 0) days += 7
    days += 7 * (weekOfYear - 1)
    if (days != 0) gc.add(DAY_OF_YEAR, days) else gc.complete()
    if (
      !isLenient() &&
      (gc.getWeekYear() != weekYear || gc.internalGet(WEEK_OF_YEAR) != weekOfYear ||
        gc.internalGet(DAY_OF_WEEK) != dayOfWeek)
    ) throw new IllegalArgumentException()
    set(ERA, gc.internalGet(ERA))
    set(YEAR, gc.internalGet(YEAR))
    set(MONTH, gc.internalGet(MONTH))
    set(DAY_OF_MONTH, gc.internalGet(DAY_OF_MONTH))
    internalSet(WEEK_OF_YEAR, weekOfYear)
    complete()
  }

  override def getWeeksInWeekYear(): Int = {
    val gc = clone().asInstanceOf[GregorianCalendar]
    gc.setLenient(true)
    val weekYear = gc.getWeekYear()
    if (weekYear == gc.internalGet(YEAR)) gc.getActualMaximum(WEEK_OF_YEAR)
    else {
      gc.set(DAY_OF_YEAR, 1)
      gc.set(YEAR, weekYear)
      gc.getActualMaximum(WEEK_OF_YEAR)
    }
  }

  override def getCalendarType(): String = "gregory"

  // ---------------------------------------------------------------- fields <-> time

  override protected def computeFields(): Unit = {
    if (isPartiallyNormalized()) {
      // computeTime normalized the set fields only: compute the others, keeping a user-set zone offset
      var mask = getSetStateFields()
      val fieldMask = ~mask & ALL_FIELDS
      if (fieldMask != 0 || lastCalendarGregorian.isEmpty)
        mask |= computeFields(fieldMask, mask & (ZONE_OFFSET_MASK | DST_OFFSET_MASK))
      setFieldsComputed(mask)
    } else {
      computeFields(ALL_FIELDS, 0)
      setFieldsComputed(ALL_FIELDS)
    }
  }

  /** Computes the fields in `fieldMask` from `time`, using ZONE_OFFSET/DST_OFFSET as set when they are in
    * `tzMask`. Returns the mask of the fields that were computed.
    */
  private def computeFields(fieldMask: Int, tzMask: Int): Int = computeFields(fieldMask, tzMask, false, 0L)

  /** As `computeFields(fieldMask, tzMask)`; when `offsetsKnown`, `knownOffsets` are the zone's offsets at `time`. */
  private def computeFields(fieldMask: Int, tzMask: Int, offsetsKnown: Boolean, knownOffsets: Long): Int = {
    var rawOffset = 0
    var dstOffset = 0
    if (tzMask != (ZONE_OFFSET_MASK | DST_OFFSET_MASK)) {
      val offsets = if (offsetsKnown) knownOffsets else offsetsAt(getZone(), time)
      rawOffset = ZoneInfo.standardOf(offsets)
      dstOffset = ZoneInfo.dstOf(offsets)
    }
    if (tzMask != 0) {
      if (isFieldSet(tzMask, ZONE_OFFSET)) rawOffset = internalGet(ZONE_OFFSET)
      if (isFieldSet(tzMask, DST_OFFSET)) dstOffset = internalGet(DST_OFFSET)
    }
    val zoneOffset = rawOffset + dstOffset

    val fixedDate = localFixedDate(time, zoneOffset)
    val timeOfDay = localTimeOfDay(time, zoneOffset)

    val gregorian = fixedDate >= gregorianCutoverDate
    val d = dateFromFixed(fixedDate, gregorian)
    lastCalendarGregorian = if (gregorian) GregorianCalendar.SomeTrue else GregorianCalendar.SomeFalse
    cachedFixedDate = fixedDate

    var era = AD
    var year = d.year
    if (year <= 0) {
      year = 1 - year
      era = BC
    }
    internalSet(ERA, era)
    internalSet(YEAR, year)
    var mask = fieldMask | ERA_MASK | YEAR_MASK

    if ((fieldMask & (MONTH_MASK | DAY_OF_MONTH_MASK | DAY_OF_WEEK_MASK)) != 0) {
      internalSet(MONTH, d.month - 1)
      internalSet(DAY_OF_MONTH, d.day)
      internalSet(DAY_OF_WEEK, dayOfWeek(fixedDate))
      mask |= MONTH_MASK | DAY_OF_MONTH_MASK | DAY_OF_WEEK_MASK
    }

    if (
      (fieldMask & (HOUR_OF_DAY_MASK | AM_PM_MASK | HOUR_MASK | MINUTE_MASK | SECOND_MASK |
        MILLISECOND_MASK)) != 0
    ) {
      var t = timeOfDay.toInt
      internalSet(MILLISECOND, t % 1000)
      t /= 1000
      internalSet(SECOND, t % 60)
      t /= 60
      internalSet(MINUTE, t % 60)
      t /= 60
      internalSet(HOUR_OF_DAY, t)
      internalSet(AM_PM, t / 12)
      internalSet(HOUR, t % 12)
      mask |= HOUR_OF_DAY_MASK | AM_PM_MASK | HOUR_MASK | MINUTE_MASK | SECOND_MASK | MILLISECOND_MASK
    }

    if ((fieldMask & (ZONE_OFFSET_MASK | DST_OFFSET_MASK)) != 0) {
      internalSet(ZONE_OFFSET, rawOffset)
      internalSet(DST_OFFSET, dstOffset)
      mask |= ZONE_OFFSET_MASK | DST_OFFSET_MASK
    }

    if ((fieldMask & (DAY_OF_YEAR_MASK | WEEK_OF_YEAR_MASK | WEEK_OF_MONTH_MASK | DAY_OF_WEEK_IN_MONTH_MASK)) != 0) {
      val normalizedYear = d.year
      var fixedDateJan1 = (if (gregorian) gregorianFixed(normalizedYear, 1, 1) else julianFixed(normalizedYear, 1, 1))
      var fixedDateMonth1 = fixedDate - d.day + 1
      val cutoverYear = if (gregorian) gregorianCutoverYear else gregorianCutoverYearJulian
      if (normalizedYear == cutoverYear) {
        // the cutover year (and month) start in the Julian calendar
        if (gregorianCutoverYearJulian <= gregorianCutoverYear) {
          fixedDateJan1 = hybridJan1(normalizedYear)
          if (fixedDate >= gregorianCutoverDate) fixedDateMonth1 = getFixedDateMonth1(d, fixedDate)
        }
      }
      val dayOfYear = (fixedDate - fixedDateJan1).toInt + 1
      val relativeDayOfMonth = (fixedDate - fixedDateMonth1).toInt
      internalSet(DAY_OF_YEAR, dayOfYear)
      internalSet(DAY_OF_WEEK_IN_MONTH, relativeDayOfMonth / 7 + 1)

      internalSet(WEEK_OF_YEAR, weekOfYear(fixedDate, normalizedYear, fixedDateJan1))
      internalSet(WEEK_OF_MONTH, getWeekNumber(fixedDateMonth1, fixedDate))
      mask |= DAY_OF_YEAR_MASK | WEEK_OF_YEAR_MASK | WEEK_OF_MONTH_MASK | DAY_OF_WEEK_IN_MONTH_MASK
    }
    mask
  }

  /** WEEK_OF_YEAR of `fixedDate` in the (hybrid) year `normalizedYear` starting at `fixedDateJan1`. */
  private def weekOfYear(fixedDate: Long, normalizedYear: Int, fixedDateJan1: Long): Int = {
    var weekOfYear = getWeekNumber(fixedDateJan1, fixedDate)
    if (weekOfYear == 0) {
      // the date belongs to the last week of the previous year
      val fixedDec31 = fixedDateJan1 - 1
      val prevJan1 = hybridJan1(dateOfFixed(fixedDec31).year)
      weekOfYear = getWeekNumber(prevJan1, fixedDec31)
    } else if (
      weekOfYear >= 52 ||
      (normalizedYear <= gregorianCutoverYear && normalizedYear >= gregorianCutoverYearJulian - 1)
    ) {
      // the date may belong to the first week of the next year (around the cutover, years are short)
      val nextJan1 = hybridJan1(normalizedYear + 1)
      val nextJan1st = dayOfWeekOnOrBefore(nextJan1 + 6, getFirstDayOfWeek())
      val ndays = (nextJan1st - nextJan1).toInt
      if (ndays >= getMinimalDaysInFirstWeek() && fixedDate >= nextJan1st - 7) weekOfYear = 1
    }
    weekOfYear
  }

  /** The fixed date of the first day of month `month` (0-based) of the hybrid year `year` (normalized). */
  private def hybridMonth1(yearArg: Int, monthArg: Int): Long = {
    val year = yearArg + Math.floorDiv(monthArg, 12)
    val month = Math.floorMod(monthArg, 12) + 1
    val j = julianFixed(year, month, 1)
    val g = gregorianFixed(year, month, 1)
    if (j < gregorianCutoverDate) j
    else if (g >= gregorianCutoverDate) g
    else gregorianCutoverDate // the month starts with the cutover
  }

  /** The week number of `fixedDate` in the period (year or month) starting at `fixedDay1`. */
  private def getWeekNumber(fixedDay1: Long, fixedDate: Long): Int = {
    var fixedDay1st = dayOfWeekOnOrBefore(fixedDay1 + 6, getFirstDayOfWeek())
    val ndays = (fixedDay1st - fixedDay1).toInt
    if (ndays >= getMinimalDaysInFirstWeek()) fixedDay1st -= 7
    val normalizedDayOfPeriod = (fixedDate - fixedDay1st).toInt
    Math.floorDiv(normalizedDayOfPeriod, 7) + 1
  }

  override protected def computeTime(): Unit = {
    var originalFields: Array[Int] = null
    if (!isLenient()) {
      originalFields = new Array[Int](FIELD_COUNT)
      var field = 0
      while (field < FIELD_COUNT) {
        val value = internalGet(field)
        if (isExternallySet(field) && (value < getMinimum(field) || value > getMaximum(field)))
          throw new IllegalArgumentException(getFieldName(field))
        originalFields(field) = value
        field += 1
      }
    }

    var fieldMask = selectFields()

    var year = if (isSet(YEAR)) internalGet(YEAR) else EPOCH_YEAR
    val era = internalGetEra()
    if (era == BC) year = 1 - year
    else if (era != AD) throw new IllegalArgumentException("Invalid era")

    // a year <= 0 without an explicit era makes ERA part of the result
    if (year <= 0 && !isSet(ERA)) {
      fieldMask |= ERA_MASK
      setFieldsComputed(ERA_MASK)
    }

    var timeOfDay = 0L
    if (isFieldSet(fieldMask, HOUR_OF_DAY)) timeOfDay += internalGet(HOUR_OF_DAY).toLong
    else {
      timeOfDay += internalGet(HOUR)
      if (isFieldSet(fieldMask, AM_PM)) timeOfDay += 12L * internalGet(AM_PM)
    }
    timeOfDay *= 60
    timeOfDay += internalGet(MINUTE)
    timeOfDay *= 60
    timeOfDay += internalGet(SECOND)
    timeOfDay *= 1000
    timeOfDay += internalGet(MILLISECOND)
    var fixedDate = timeOfDay / ONE_DAY
    timeOfDay %= ONE_DAY
    while (timeOfDay < 0) {
      timeOfDay += ONE_DAY
      fixedDate -= 1
    }

    fixedDate = resolveFixedDate(fixedDate, year, fieldMask)

    var millis = (fixedDate - EPOCH_OFFSET) * ONE_DAY + timeOfDay

    val tzMask = fieldMask & (ZONE_OFFSET_MASK | DST_OFFSET_MASK)
    var rawOffset = 0
    var dstOffset = 0
    // the UTC instant the zone offsets were taken at, when they come from one (tzdb zones)
    var offsetsInstant = NoInstant
    var offsets = 0L
    if (tzMask != (ZONE_OFFSET_MASK | DST_OFFSET_MASK)) {
      val zone = getZone()
      val rules = if (isZoneInfo(zone)) rulesOf(zone) else null
      if (rules != null && !rules.isFixedOffset()) {
        // Scala Native: outside a gap the probes already found the total offset at the reference instant
        val wo = wallOffset(zone, millis)
        offsetsInstant = millis - wallOffsetOf(wo)
        offsets =
          if (wallOffsetInGap(wo)) offsetsAt(zone, offsetsInstant)
          else zone.asInstanceOf[ZoneInfo].offsetsAtWithTotal(offsetsInstant, wallOffsetOf(wo))
      } else {
        offsetsInstant = wallInstant(zone, millis)
        offsets =
          if (offsetsInstant != NoInstant) offsetsAt(zone, offsetsInstant)
          else
            offsetsByWall(zone, millis, if (isFieldSet(fieldMask, ZONE_OFFSET)) internalGet(ZONE_OFFSET) else Int.MinValue)
      }
      rawOffset = ZoneInfo.standardOf(offsets)
      dstOffset = ZoneInfo.dstOf(offsets)
    }
    if (tzMask != 0) {
      if (isFieldSet(tzMask, ZONE_OFFSET)) rawOffset = internalGet(ZONE_OFFSET)
      if (isFieldSet(tzMask, DST_OFFSET)) dstOffset = internalGet(DST_OFFSET)
    }
    millis -= rawOffset + dstOffset

    time = millis

    // Scala Native: outside a DST gap the time lands on the instant the offsets were taken at; computeFields reuses
    // them instead of looking the zone up again
    val mask = computeFields(fieldMask | getSetStateFields(), tzMask, tzMask == 0 && offsetsInstant == time, offsets)

    if (!isLenient()) {
      var field = 0
      while (field < FIELD_COUNT) {
        if (isExternallySet(field) && originalFields(field) != internalGet(field)) {
          val s = originalFields(field).toString + " -> " + internalGet(field)
          // restore the fields as they were set
          System.arraycopy(originalFields, 0, fields, 0, fields.length)
          throw new IllegalArgumentException(getFieldName(field) + ": " + s)
        }
        field += 1
      }
    }
    setFieldsNormalized(mask)
  }

  /** The fixed date of the date fields in `fieldMask` for the normalized `year`, choosing between the
    * Julian and the Gregorian reading around the cutover.
    */
  private def resolveFixedDate(dayOffset: Long, year: Int, fieldMask: Int): Long = {
    // dayOffset carries whole days of an out-of-range time of day; it takes part in the cutover decision
    if (year > gregorianCutoverYear && year > gregorianCutoverYearJulian) {
      val gfd = dayOffset + getFixedDate(true, year, fieldMask)
      if (gfd >= gregorianCutoverDate) gfd
      else chooseCutoverDate(year, fieldMask, gfd, dayOffset + getFixedDate(false, year, fieldMask))
    } else if (year < gregorianCutoverYear && year < gregorianCutoverYearJulian) {
      val jfd = dayOffset + getFixedDate(false, year, fieldMask)
      if (jfd < gregorianCutoverDate) jfd
      else chooseCutoverDate(year, fieldMask, jfd, jfd)
    } else
      chooseCutoverDate(
        year,
        fieldMask,
        dayOffset + getFixedDate(true, year, fieldMask),
        dayOffset + getFixedDate(false, year, fieldMask)
      )
  }

  private def chooseCutoverDate(year: Int, fieldMask: Int, gfd: Long, jfd: Long): Long = {
    val relativeToYear = isFieldSet(fieldMask, DAY_OF_YEAR) || isFieldSet(fieldMask, WEEK_OF_YEAR)
    if (relativeToYear && gregorianCutoverYear == gregorianCutoverYearJulian) jfd
    else if (relativeToYear && year == gregorianCutoverYear) gfd
    else if (gfd >= gregorianCutoverDate) {
      if (jfd >= gregorianCutoverDate) gfd
      // overlapping dates: keep the calendar system of the previous computation
      else if (lastCalendarGregorian.getOrElse(true)) gfd
      else jfd
    } else if (jfd < gregorianCutoverDate) jfd
    else {
      // a date skipped by the cutover (e.g. 1582-10-10): the Julian reading, which lands after the cutover
      if (!isLenient()) throw new IllegalArgumentException("the specified date doesn't exist")
      jfd
    }
  }

  /** The fixed date of the date fields in `fieldMask` in the Gregorian or the Julian calendar. */
  private def getFixedDate(gregorian: Boolean, yearArg: Int, fieldMask: Int): Long = {
    var year = yearArg
    var month = JANUARY
    if (isFieldSet(fieldMask, MONTH)) {
      month = internalGet(MONTH)
      if (month > DECEMBER) {
        year += month / 12
        month %= 12
      } else if (month < JANUARY) {
        year += Math.floorDiv(month, 12)
        month = Math.floorMod(month, 12)
      }
    }

    var fixedDate = if (gregorian) gregorianFixed(year, month + 1, 1) else julianFixed(year, month + 1, 1)
    if (isFieldSet(fieldMask, MONTH)) {
      if (isFieldSet(fieldMask, DAY_OF_MONTH)) {
        // DAY_OF_MONTH may be in the mask only as the month fallback without being set
        if (isSet(DAY_OF_MONTH)) fixedDate += internalGet(DAY_OF_MONTH) - 1
      } else if (isFieldSet(fieldMask, WEEK_OF_MONTH)) {
        var firstDayOfWeek = dayOfWeekOnOrBefore(fixedDate + 6, getFirstDayOfWeek())
        if (firstDayOfWeek - fixedDate >= getMinimalDaysInFirstWeek()) firstDayOfWeek -= 7
        if (isFieldSet(fieldMask, DAY_OF_WEEK))
          firstDayOfWeek = dayOfWeekOnOrBefore(firstDayOfWeek + 6, internalGet(DAY_OF_WEEK))
        fixedDate = firstDayOfWeek + 7L * (internalGet(WEEK_OF_MONTH) - 1)
      } else {
        val dayOfWeek = if (isFieldSet(fieldMask, DAY_OF_WEEK)) internalGet(DAY_OF_WEEK) else getFirstDayOfWeek()
        val dowim = if (isFieldSet(fieldMask, DAY_OF_WEEK_IN_MONTH)) internalGet(DAY_OF_WEEK_IN_MONTH) else 1
        if (dowim >= 0) fixedDate = dayOfWeekOnOrBefore(fixedDate + 7L * dowim - 1, dayOfWeek)
        else {
          // counted from the end of the month
          val lastDate = monthLength(month, year) + 7 * (dowim + 1)
          fixedDate = dayOfWeekOnOrBefore(fixedDate + lastDate - 1, dayOfWeek)
        }
      }
    } else {
      if (
        year == gregorianCutoverYear && gregorian && fixedDate < gregorianCutoverDate &&
        gregorianCutoverYear != gregorianCutoverYearJulian
      ) fixedDate = gregorianCutoverDate
      if (isFieldSet(fieldMask, DAY_OF_YEAR)) fixedDate += internalGet(DAY_OF_YEAR) - 1L
      else {
        var firstDayOfWeek = dayOfWeekOnOrBefore(fixedDate + 6, getFirstDayOfWeek())
        if (firstDayOfWeek - fixedDate >= getMinimalDaysInFirstWeek()) firstDayOfWeek -= 7
        if (isFieldSet(fieldMask, DAY_OF_WEEK)) {
          val dayOfWeek = internalGet(DAY_OF_WEEK)
          if (dayOfWeek != getFirstDayOfWeek()) firstDayOfWeek = dayOfWeekOnOrBefore(firstDayOfWeek + 6, dayOfWeek)
        }
        fixedDate = firstDayOfWeek + 7L * (internalGet(WEEK_OF_YEAR) - 1)
      }
    }
    fixedDate
  }

  // ---------------------------------------------------------------- java.time interop

  def toZonedDateTime(): ZonedDateTime =
    ZonedDateTime.ofInstant(Instant.ofEpochMilli(getTimeInMillis()), getTimeZone().toZoneId())

  // ---------------------------------------------------------------- identity

  override def equals(obj: Any): Boolean = obj match {
    case gc: GregorianCalendar => super.equals(obj) && gregorianCutover == gc.gregorianCutover
    case _                     => false
  }

  override def hashCode(): Int = super.hashCode() ^ gregorianCutoverDate.toInt

  override def clone(): AnyRef = super.clone()
}

object GregorianCalendar {

  /** `lastCalendarGregorian` values, so computeFields does not allocate a Some per call. */
  private[util] val SomeTrue: Option[Boolean] = Some(true)
  private[util] val SomeFalse: Option[Boolean] = Some(false)


  /** Era before the common era (year 1 BC is normalized year 0). */
  final val BC = 0

  /** The common era. */
  final val AD = 1

  def from(zdt: ZonedDateTime): GregorianCalendar = {
    val cal = new GregorianCalendar(TimeZone.getTimeZone(zdt.getZone()))
    cal.setGregorianChange(new Date(Long.MinValue))
    cal.setFirstDayOfWeek(Calendar.MONDAY)
    cal.setMinimalDaysInFirstWeek(4)
    try
      cal.setTimeInMillis(
        Math.addExact(Math.multiplyExact(zdt.toEpochSecond(), 1000L), zdt.get(ChronoField.MILLI_OF_SECOND).toLong)
      )
    catch { case ex: ArithmeticException => throw new IllegalArgumentException(ex) }
    cal
  }

  private final val EPOCH_YEAR = 1970

  /** Fixed date (0001-01-01 Gregorian = 1) of 1970-01-01. */
  private final val EPOCH_OFFSET = 719163L

  private final val ONE_SECOND = 1000L
  private final val ONE_MINUTE = 60 * ONE_SECOND
  private final val ONE_HOUR = 60 * ONE_MINUTE
  private final val ONE_DAY = 24 * ONE_HOUR

  /** 1582-10-15T00:00:00Z */
  private final val DEFAULT_GREGORIAN_CUTOVER = -12219292800000L

  private final val DEFAULT_CUTOVER_FIXED_DATE = 577736L

  private val MONTH_LENGTH = Array(31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
  private val LEAP_MONTH_LENGTH = Array(31, 29, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)

  private val MIN_VALUES = Array(
    BC, // ERA
    1, // YEAR
    Calendar.JANUARY, // MONTH
    1, // WEEK_OF_YEAR
    0, // WEEK_OF_MONTH
    1, // DAY_OF_MONTH
    1, // DAY_OF_YEAR
    Calendar.SUNDAY, // DAY_OF_WEEK
    1, // DAY_OF_WEEK_IN_MONTH
    Calendar.AM, // AM_PM
    0, // HOUR
    0, // HOUR_OF_DAY
    0, // MINUTE
    0, // SECOND
    0, // MILLISECOND
    -13 * ONE_HOUR.toInt, // ZONE_OFFSET
    0 // DST_OFFSET
  )

  private val LEAST_MAX_VALUES = Array(
    AD, // ERA
    292269054, // YEAR
    Calendar.DECEMBER, // MONTH
    52, // WEEK_OF_YEAR
    4, // WEEK_OF_MONTH
    28, // DAY_OF_MONTH
    365, // DAY_OF_YEAR
    Calendar.SATURDAY, // DAY_OF_WEEK
    4, // DAY_OF_WEEK_IN_MONTH
    Calendar.PM, // AM_PM
    11, // HOUR
    23, // HOUR_OF_DAY
    59, // MINUTE
    59, // SECOND
    999, // MILLISECOND
    14 * ONE_HOUR.toInt, // ZONE_OFFSET
    20 * ONE_MINUTE.toInt // DST_OFFSET
  )

  private val MAX_VALUES = Array(
    AD, // ERA
    292278994, // YEAR
    Calendar.DECEMBER, // MONTH
    53, // WEEK_OF_YEAR
    6, // WEEK_OF_MONTH
    31, // DAY_OF_MONTH
    366, // DAY_OF_YEAR
    Calendar.SATURDAY, // DAY_OF_WEEK
    6, // DAY_OF_WEEK_IN_MONTH
    Calendar.PM, // AM_PM
    11, // HOUR
    23, // HOUR_OF_DAY
    59, // MINUTE
    59, // SECOND
    999, // MILLISECOND
    14 * ONE_HOUR.toInt, // ZONE_OFFSET
    2 * ONE_HOUR.toInt // DST_OFFSET
  )

  // ---------------------------------------------------------------- calendar arithmetic on fixed dates

  /** A date in one calendar system: normalized year (0 = 1 BC), month 1..12, day 1..31. */
  private final class CalDate(val year: Int, val month: Int, val day: Int)

  private def isGregorianLeap(year: Long): Boolean =
    (year % 4 == 0) && ((year % 100 != 0) || (year % 400 == 0))

  private def isJulianLeap(year: Long): Boolean = Math.floorMod(year, 4L) == 0

  private def gregorianFixed(year: Long, month: Int, day: Int): Long = {
    val py = year - 1
    var days = 365 * py + Math.floorDiv(py, 4L) - Math.floorDiv(py, 100L) + Math.floorDiv(py, 400L) +
      (367L * month - 362) / 12 + day
    if (month > 2) days -= (if (isGregorianLeap(year)) 1 else 2)
    days
  }

  private def julianFixed(year: Long, month: Int, day: Int): Long = {
    val py = year - 1
    // Julian 0001-01-01 is Gregorian 0000-12-30, fixed date -1
    var days = -2 + 365 * py + Math.floorDiv(py, 4L) + (367L * month - 362) / 12 + day
    if (month > 2) days -= (if (isJulianLeap(year)) 1 else 2)
    days
  }

  private def gregorianYearFromFixed(fixedDate: Long): Int = {
    val d0 = fixedDate - 1
    val n400 = Math.floorDiv(d0, 146097L)
    val d1 = Math.floorMod(d0, 146097L)
    val n100 = d1 / 36524
    val d2 = d1 % 36524
    val n4 = d2 / 1461
    val d3 = d2 % 1461
    val n1 = d3 / 365
    val year = 400 * n400 + 100 * n100 + 4 * n4 + n1
    (if (n100 != 4 && n1 != 4) year + 1 else year).toInt
  }

  private def julianYearFromFixed(fixedDate: Long): Int =
    Math.floorDiv(4 * (fixedDate + 1) + 1464, 1461L).toInt

  private def dateFromFixed(fixedDate: Long, gregorian: Boolean): CalDate = {
    val year = if (gregorian) gregorianYearFromFixed(fixedDate) else julianYearFromFixed(fixedDate)
    def fixed(m: Int, d: Int): Long = if (gregorian) gregorianFixed(year, m, d) else julianFixed(year, m, d)
    val leap = if (gregorian) isGregorianLeap(year) else isJulianLeap(year)
    var priorDays = fixedDate - fixed(1, 1)
    if (fixedDate >= fixed(3, 1)) priorDays += (if (leap) 1 else 2)
    val month = Math.floorDiv(12 * priorDays + 373, 367L).toInt
    new CalDate(year, month, (fixedDate - fixed(month, 1)).toInt + 1)
  }

  /** SUNDAY (1) .. SATURDAY (7); fixed date 1 is a Monday. */
  private def dayOfWeek(fixedDate: Long): Int = Math.floorMod(fixedDate, 7L).toInt + Calendar.SUNDAY

  /** The fixed date of the given day of week on or before `fixedDate`. */
  private def dayOfWeekOnOrBefore(fixedDate: Long, dayOfWeek: Int): Long =
    fixedDate - Math.floorMod(fixedDate - (dayOfWeek - 1), 7L)

  /** [local fixed date, local millis of day] of the UTC instant `utc` at `zoneOffset`, without overflowing
    * near Long.MinValue/MaxValue.
    */
  private def localDateTime(utc: Long, zoneOffset: Int): Array[Long] =
    Array(localFixedDate(utc, zoneOffset), localTimeOfDay(utc, zoneOffset))

  /** The local fixed date of `localDateTime`, without allocating. */
  private def localFixedDate(utc: Long, zoneOffset: Int): Long = {
    var fixedDate = zoneOffset / ONE_DAY + utc / ONE_DAY
    var timeOfDay = zoneOffset % ONE_DAY + utc % ONE_DAY
    if (timeOfDay >= ONE_DAY) fixedDate += 1
    else
      while (timeOfDay < 0) {
        timeOfDay += ONE_DAY
        fixedDate -= 1
      }
    fixedDate + EPOCH_OFFSET
  }

  /** The local millis of day of `localDateTime`, without allocating. */
  private def localTimeOfDay(utc: Long, zoneOffset: Int): Long = {
    var timeOfDay = zoneOffset % ONE_DAY + utc % ONE_DAY
    if (timeOfDay >= ONE_DAY) timeOfDay -= ONE_DAY
    else while (timeOfDay < 0) timeOfDay += ONE_DAY
    timeOfDay
  }

  private def getRolledValue(value: Int, amount: Int, min: Int, max: Int): Int = {
    val range = max - min + 1
    val amt = amount % range
    var n = value + amt
    if (n > max) n -= range
    else if (n < min) n += range
    n
  }

  // ---------------------------------------------------------------- time zone offsets

  /** True for tzdb-backed zones (the JDK's `sun.util.calendar.ZoneInfo`). */
  private def isZoneInfo(zone: TimeZone): Boolean = zone.isInstanceOf[ZoneInfo]

  /** The tzdb rules behind a ZoneInfo zone: the rules its `getOffset` uses, so both always agree. Like the JDK's
    * ZoneInfo, they stay with the zone when `setID` renames it.
    *
    * Not looked up by ID (`zone.toZoneId().getRules()`): `TimeZone.getDefault()` hands out a fresh clone per call,
    * so an identity-keyed cache missed every time, and each lookup rebuilt the zone through scala-java-time's
    * provider (maps, a regex). That made every `getDate`/`getTimestamp` with a default calendar about 24 µs
    * (docs/benchmark-results/2026-11-21-e2e.md).
    */
  private def rulesOf(zone: TimeZone): ZoneRules | Null = zone.asInstanceOf[ZoneInfo].rules

  /** [standard offset, daylight saving] of the zone at the UTC instant `utc`, packed (`ZoneInfo.packOffsets`). */
  private def offsetsAt(zone: TimeZone, utc: Long): Long =
    if (isZoneInfo(zone)) zone.asInstanceOf[ZoneInfo].offsetsAt(utc)
    else {
      val total = zone.getOffset(utc)
      val raw = zone.getRawOffset()
      ZoneInfo.packOffsets(raw, total - raw)
    }

  /** Marks "no UTC instant" for `wallInstant`. */
  private final val NoInstant = Long.MinValue

  /** The UTC instant whose offsets apply to the local wall time `wall` in a tzdb zone, or `NoInstant` for other
    * zones (their offsets by wall time are not those of one instant).
    */
  private def wallInstant(zone: TimeZone, wall: Long): Long = {
    val rules = if (isZoneInfo(zone)) rulesOf(zone) else null
    if (rules == null) NoInstant
    else if (rules.isFixedOffset()) wall - zone.getRawOffset()
    else wallReference(zone, wall)
  }

  /** A UTC instant whose offsets apply to the local wall time `wall` of a tzdb zone: in a gap one just before the
    * transition, in an overlap one after it (standard time), otherwise `wall` at its valid offset.
    *
    * Scala Native: found with `getOffset(long)` probes only. `ZoneRules.getTransition(LocalDateTime)` gives the same
    * answer, but scala-java-time's `getOffsetInfo` returns from inside a closure, which throws, and on Scala Native
    * that cost about 80 µs per call (every `getDate`/`getTimestamp` with a calendar). Equivalent for all tzdb zones
    * from 1900 to 2100 around every transition; it assumes no two transitions of a zone are under a day apart.
    */
  private def wallReference(zone: TimeZone, wall: Long): Long = wall - wallOffsetOf(wallOffset(zone, wall))

  /** For `wallReference`: the offset `o` with `wall - o` the reference instant, packed with whether `wall` is in a
    * gap. Outside a gap `o` is also the zone's total offset at that instant; in a gap it is not.
    */
  private def wallOffset(zone: TimeZone, wall: Long): Long = {
    val raw = zone.getRawOffset()
    val o1 = zone.getOffset(wall - raw)
    // before 1900 ZoneInfo has no transitions: the zone's raw offset applies (see TimeZone.scala)
    if (wall - raw < ZoneInfo.UTC1900) return wallOffsetValid(o1)
    // wall - o1 is the instant already probed when o1 == raw
    val o2 = if (o1 == raw) o1 else zone.getOffset(wall - o1)
    val valid =
      if (o2 == o1) o1
      else {
        val o3 = zone.getOffset(wall - o2)
        if (o3 == o2) o2
        else return wallOffsetGap(Math.max(o1, o2)) // gap: probes alternate; the earlier instant is before it
      }
    // overlap: the offset on the other side of a nearby transition is valid for this wall time too
    val before = zone.getOffset(wall - valid - 86400000L)
    val after = zone.getOffset(wall - valid + 86400000L)
    val other =
      if (before != valid && zone.getOffset(wall - before) == before) before
      else if (after != valid && zone.getOffset(wall - after) == after) after
      else return wallOffsetValid(valid)
    wallOffsetValid(Math.min(valid, other)) // overlap: the later instant is after the transition
  }

  private inline def wallOffsetValid(offset: Int): Long = offset.toLong & 0xffffffffL
  private inline def wallOffsetGap(offset: Int): Long = (1L << 32) | (offset.toLong & 0xffffffffL)
  private inline def wallOffsetOf(packed: Long): Int = packed.toInt
  private inline def wallOffsetInGap(packed: Long): Boolean = (packed >>> 32) != 0

  /** [standard offset, daylight saving] that apply to the local wall time `wall` (local millis).
    *
    * tzdb zones: in a gap the offsets before the transition, in an overlap those after it (standard time).
    * Other zones: the offsets at `wall - rawOffset` (`gmtOffset` if ZONE_OFFSET is set, else the zone's raw
    * offset), as the JDK's `TimeZone.getOffsets`.
    */
  private def offsetsByWall(zone: TimeZone, wall: Long, gmtOffset: Int): Long = {
    val instant = wallInstant(zone, wall)
    if (instant != NoInstant) offsetsAt(zone, instant)
    else {
      val raw = if (gmtOffset != Int.MinValue) gmtOffset else zone.getRawOffset()
      val utc = wall - raw
      val zoneRaw = zone.getRawOffset()
      val dst = if (zone.inDaylightTime(new Date(utc))) zone.getDSTSavings() else 0
      ZoneInfo.packOffsets(zoneRaw, dst)
    }
  }
}
