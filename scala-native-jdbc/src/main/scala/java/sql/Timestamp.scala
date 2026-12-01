/*
 * Copyright 2025 Lorenzo Gabriele
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

/*
 * Modified by VirtusLab in 2026. The changes are Copyright (c) 2026 VirtusLab,
 * SPDX-License-Identifier: Apache-2.0.
 */

package java.sql

import java.time.{Instant, LocalDateTime}

import SqlDateTimeSupport.{DATE, DAY, HOURS, MINUTES, MONTH, SECONDS, YEAR}

/** Scala Native: `java.sql.Timestamp` with the JDK 17 behaviour.
  *
  * A thin wrapper around `java.util.Date` that adds a separate nanoseconds field, so that it can hold the
  * SQL `TIMESTAMP` fractional seconds value.
  *
  * The JDK keeps only the whole seconds in the `java.util.Date` part and adds `nanos / 1000000` in its
  * `getTime` override. Scala Native's javalib `java.util.Date` reads its millisecond field directly in
  * `before`/`after`/`compareTo`/`equals`/`hashCode` (the JDK calls the overridable `getTime`), so here the
  * `java.util.Date` part holds the whole seconds plus `nanos / 1000000`, which is the JDK's `getTime()`
  * value. Every observable result is the JDK's.
  */
@SerialVersionUID(2745179027874758501L)
class Timestamp(time: Long) extends java.util.Date(time) {

  /** The fractional seconds, 0 to 999,999,999. */
  private var nanos: Int = Timestamp.nanosOfMillis(time)

  /** Constructs a `Timestamp` object for the given local date and time.
    *
    * @param year
    *   the year minus 1900
    * @param month
    *   0 to 11
    * @param date
    *   1 to 31
    * @param hour
    *   0 to 23
    * @param minute
    *   0 to 59
    * @param second
    *   0 to 59
    * @param nano
    *   0 to 999,999,999
    * @throws IllegalArgumentException
    *   if the nano argument is out of bounds
    */
  @deprecated("instead use the constructor Timestamp(long millis)", "1.2")
  def this(year: Int, month: Int, date: Int, hour: Int, minute: Int, second: Int, nano: Int) = {
    this(SqlDateTimeSupport.toMillis(year, month, date, hour, minute, second))
    if (nano > 999999999 || nano < 0) {
      throw new IllegalArgumentException("nanos > 999999999 or < 0")
    }
    setNanosUnchecked(nano)
  }

  /** Stores `n` and keeps the `java.util.Date` part at whole seconds + `n / 1000000`. */
  private def setNanosUnchecked(n: Int): Unit = {
    val wholeSeconds = Math.floorDiv(super.getTime(), 1000L) * 1000L
    super.setTime(wholeSeconds + n / 1000000)
    nanos = n
  }

  /** Sets this `Timestamp` object to represent a point in time that is `time` milliseconds after January 1,
    * 1970 00:00:00 GMT.
    */
  override def setTime(time: Long): Unit = {
    super.setTime(time)
    nanos = Timestamp.nanosOfMillis(time)
  }

  /** Returns the number of milliseconds since January 1, 1970, 00:00:00 GMT represented by this `Timestamp`
    * object.
    */
  override def getTime(): Long = super.getTime()

  /** Formats a timestamp in JDBC timestamp escape format, `yyyy-mm-dd hh:mm:ss.fffffffff`, where `fffffffff`
    * indicates nanoseconds with trailing zeros removed (but at least one digit).
    */
  override def toString(): String = {
    val f = SqlDateTimeSupport.fields(getTime())
    val year = f(YEAR) + 1900
    val month = f(MONTH) + 1
    val day = f(DATE)
    val hour = f(HOURS)
    val minute = f(MINUTES)
    val second = f(SECONDS)

    var trailingZeros = 0
    var tmpNanos = nanos
    if (tmpNanos == 0) {
      trailingZeros = 8
    } else {
      while (tmpNanos % 10 == 0) {
        tmpNanos /= 10
        trailingZeros += 1
      }
    }

    // the year may be any number between 0 and 292278995
    var count = 10000
    var yearSize = 4
    while (year >= count && count < 1000000000) {
      yearSize += 1
      count *= 10
    }

    val buf = new scala.Array[Char](25 + yearSize - trailingZeros)
    SqlDateTimeSupport.formatDecimalInt(year, buf, 0, yearSize)
    buf(yearSize) = '-'
    SqlDateTimeSupport.formatDecimalInt(month, buf, yearSize + 1, 2)
    buf(yearSize + 3) = '-'
    SqlDateTimeSupport.formatDecimalInt(day, buf, yearSize + 4, 2)
    buf(yearSize + 6) = ' '
    SqlDateTimeSupport.formatDecimalInt(hour, buf, yearSize + 7, 2)
    buf(yearSize + 9) = ':'
    SqlDateTimeSupport.formatDecimalInt(minute, buf, yearSize + 10, 2)
    buf(yearSize + 12) = ':'
    SqlDateTimeSupport.formatDecimalInt(second, buf, yearSize + 13, 2)
    buf(yearSize + 15) = '.'
    SqlDateTimeSupport.formatDecimalInt(tmpNanos, buf, yearSize + 16, 9 - trailingZeros)
    new String(buf)
  }

  /** Gets this `Timestamp` object's `nanos` value. */
  def getNanos(): Int = nanos

  /** Sets this `Timestamp` object's `nanos` field to the given value.
    *
    * @throws IllegalArgumentException
    *   if the given argument is greater than 999999999 or less than 0
    */
  def setNanos(n: Int): Unit = {
    if (n > 999999999 || n < 0) {
      throw new IllegalArgumentException("nanos > 999999999 or < 0")
    }
    setNanosUnchecked(n)
  }

  /** Tests to see if this `Timestamp` object is equal to the given `Timestamp` object. */
  def equals(ts: Timestamp): Boolean =
    ts != null && getTime() == ts.getTime() && nanos == ts.nanos

  /** Tests to see if this `Timestamp` object is equal to the given object. Returns false unless `ts` is a
    * `Timestamp`.
    */
  override def equals(ts: Any): Boolean = ts match {
    case t: Timestamp => equals(t)
    case _            => false
  }

  /** Indicates whether this `Timestamp` object is earlier than the given `Timestamp` object. */
  def before(ts: Timestamp): Boolean = compareTo(ts) < 0

  /** Indicates whether this `Timestamp` object is later than the given `Timestamp` object. */
  def after(ts: Timestamp): Boolean = compareTo(ts) > 0

  /** Compares this `Timestamp` object to the given `Timestamp` object, nanoseconds included. */
  def compareTo(ts: Timestamp): Int = {
    val thisTime = this.getTime()
    val anotherTime = ts.getTime()
    val i = if (thisTime < anotherTime) -1 else if (thisTime == anotherTime) 0 else 1
    if (i == 0) {
      if (nanos < ts.nanos) -1
      else if (nanos > ts.nanos) 1
      else i
    } else i
  }

  /** Compares this `Timestamp` object to the given `Date` object; a plain `Date` is compared as a
    * `Timestamp` with its milliseconds.
    */
  override def compareTo(o: java.util.Date): Int = o match {
    case ts: Timestamp => compareTo(ts)
    case _             => compareTo(new Timestamp(o.getTime()))
  }

  /** The hash code of the `java.util.Date` milliseconds value (`getTime()`); nanos are not included. */
  override def hashCode(): Int = java.lang.Long.hashCode(getTime())

  /** Converts this `Timestamp` object to a `LocalDateTime`, in the default time zone. */
  @annotation.nowarn("cat=deprecation")
  def toLocalDateTime(): LocalDateTime =
    LocalDateTime.of(getYear() + 1900, getMonth() + 1, getDate(), getHours(), getMinutes(), getSeconds(), getNanos())

  /** Converts this `Timestamp` object to an `Instant` on the time-line, nanoseconds included. */
  override def toInstant(): Instant =
    Instant.ofEpochSecond(Math.floorDiv(super.getTime(), 1000L), nanos.toLong)

  // The deprecated java.util.Date field accessors (missing from Scala Native's javalib). As in the JDK the
  // setters change the date and time fields and leave the nanos untouched.

  @deprecated("As of JDK version 1.1", "1.1")
  override def getYear(): Int = SqlDateTimeSupport.field(getTime(), YEAR)

  @deprecated("As of JDK version 1.1", "1.1")
  override def getMonth(): Int = SqlDateTimeSupport.field(getTime(), MONTH)

  @deprecated("As of JDK version 1.1", "1.1")
  override def getDate(): Int = SqlDateTimeSupport.field(getTime(), DATE)

  @deprecated("As of JDK version 1.1", "1.1")
  override def getDay(): Int = SqlDateTimeSupport.field(getTime(), DAY)

  @deprecated("As of JDK version 1.1", "1.1")
  override def getHours(): Int = SqlDateTimeSupport.field(getTime(), HOURS)

  @deprecated("As of JDK version 1.1", "1.1")
  override def getMinutes(): Int = SqlDateTimeSupport.field(getTime(), MINUTES)

  @deprecated("As of JDK version 1.1", "1.1")
  override def getSeconds(): Int = SqlDateTimeSupport.field(getTime(), SECONDS)

  @deprecated("As of JDK version 1.1", "1.1")
  override def setYear(year: Int): Unit = setFieldKeepingNanos(YEAR, year)

  @deprecated("As of JDK version 1.1", "1.1")
  override def setMonth(month: Int): Unit = setFieldKeepingNanos(MONTH, month)

  @deprecated("As of JDK version 1.1", "1.1")
  override def setDate(date: Int): Unit = setFieldKeepingNanos(DATE, date)

  @deprecated("As of JDK version 1.1", "1.1")
  override def setHours(hours: Int): Unit = setFieldKeepingNanos(HOURS, hours)

  @deprecated("As of JDK version 1.1", "1.1")
  override def setMinutes(minutes: Int): Unit = setFieldKeepingNanos(MINUTES, minutes)

  @deprecated("As of JDK version 1.1", "1.1")
  override def setSeconds(seconds: Int): Unit = setFieldKeepingNanos(SECONDS, seconds)

  private def setFieldKeepingNanos(index: Int, value: Int): Unit =
    super.setTime(SqlDateTimeSupport.withField(super.getTime(), index, value))

  // Scala Native: javalib's java.util.Date.clone returns a plain java.util.Date; the JDK keeps the class.
  override def clone(): Object = {
    val ts = new Timestamp(getTime())
    ts.nanos = nanos
    ts
  }
}

object Timestamp {

  /** The nanos of a millisecond time value: its millisecond-of-second, never negative. */
  private def nanosOfMillis(time: Long): Int = (Math.floorMod(time, 1000L) * 1000000L).toInt

  /** Converts a `String` object in JDBC timestamp escape format to a `Timestamp` value.
    *
    * @param s
    *   timestamp in format `yyyy-[m]m-[d]d hh:mm:ss[.f...]`. The fractional seconds may be omitted. The
    *   leading zero for `mm` and `dd` may also be omitted.
    * @throws IllegalArgumentException
    *   if the given argument does not have the format `yyyy-[m]m-[d]d hh:mm:ss[.f...]`
    */
  @annotation.nowarn("cat=deprecation")
  def valueOf(s0: String): Timestamp = {
    val YEAR_LENGTH = 4
    val MONTH_LENGTH = 2
    val DAY_LENGTH = 2
    val MAX_MONTH = 12
    val MAX_DAY = 31
    var year = 0
    var month = 0
    var day = 0
    var hour = 0
    var minute = 0
    var second = 0
    var a_nanos = 0
    val formatError = "Timestamp format must be yyyy-mm-dd hh:mm:ss[.fffffffff]"

    if (s0 == null) throw new IllegalArgumentException("null string")

    // Split the string into date and time components
    val s = s0.trim()
    val dividingSpace = s.indexOf(' ')
    if (dividingSpace < 0) {
      throw new IllegalArgumentException(formatError)
    }

    // Parse the date
    val firstDash = s.indexOf('-')
    val secondDash = s.indexOf('-', firstDash + 1)

    // Parse the time
    val firstColon = s.indexOf(':', dividingSpace + 1)
    val secondColon = s.indexOf(':', firstColon + 1)
    val period = s.indexOf('.', secondColon + 1)

    // Convert the date
    var parsedDate = false
    if (firstDash > 0 && secondDash > 0 && secondDash < dividingSpace - 1) {
      if (
        firstDash == YEAR_LENGTH &&
        (secondDash - firstDash > 1 && secondDash - firstDash <= MONTH_LENGTH + 1) &&
        (dividingSpace - secondDash > 1 && dividingSpace - secondDash <= DAY_LENGTH + 1)
      ) {
        year = SqlDateTimeSupport.parseInt(s, 0, firstDash)
        month = SqlDateTimeSupport.parseInt(s, firstDash + 1, secondDash)
        day = SqlDateTimeSupport.parseInt(s, secondDash + 1, dividingSpace)

        if ((month >= 1 && month <= MAX_MONTH) && (day >= 1 && day <= MAX_DAY)) {
          parsedDate = true
        }
      }
    }
    if (!parsedDate) {
      throw new IllegalArgumentException(formatError)
    }

    // Convert the time; default missing nanos
    val len = s.length()
    if (firstColon > 0 && secondColon > 0 && secondColon < len - 1) {
      hour = SqlDateTimeSupport.parseInt(s, dividingSpace + 1, firstColon)
      minute = SqlDateTimeSupport.parseInt(s, firstColon + 1, secondColon)
      if (period > 0 && period < len - 1) {
        second = SqlDateTimeSupport.parseInt(s, secondColon + 1, period)
        var nanoPrecision = len - (period + 1)
        if (nanoPrecision > 9)
          throw new IllegalArgumentException(formatError)
        if (!Character.isDigit(s.charAt(period + 1)))
          throw new IllegalArgumentException(formatError)
        var tmpNanos = SqlDateTimeSupport.parseInt(s, period + 1, len)
        while (nanoPrecision < 9) {
          tmpNanos *= 10
          nanoPrecision += 1
        }
        a_nanos = tmpNanos
      } else if (period > 0) {
        throw new IllegalArgumentException(formatError)
      } else {
        second = SqlDateTimeSupport.parseInt(s, secondColon + 1, len)
      }
    } else {
      throw new IllegalArgumentException(formatError)
    }

    new Timestamp(year - 1900, month - 1, day, hour, minute, second, a_nanos)
  }

  /** Obtains an instance of `Timestamp` from a `LocalDateTime` object, with the same year, month, day of
    * month, hours, minutes, seconds and nanos date-time value as the provided `LocalDateTime`, in the default
    * time zone.
    *
    * @throws NullPointerException
    *   if `dateTime` is null
    */
  @annotation.nowarn("cat=deprecation")
  def valueOf(dateTime: LocalDateTime): Timestamp =
    new Timestamp(
      dateTime.getYear() - 1900,
      dateTime.getMonthValue() - 1,
      dateTime.getDayOfMonth(),
      dateTime.getHour(),
      dateTime.getMinute(),
      dateTime.getSecond(),
      dateTime.getNano()
    )

  /** Obtains an instance of `Timestamp` from an `Instant` object.
    *
    * @throws NullPointerException
    *   if `instant` is null
    * @throws IllegalArgumentException
    *   if the instant is too large to represent as a `Timestamp` (declared by the JDK; its multiplication
    *   wraps instead, so this is never thrown)
    */
  def from(instant: Instant): Timestamp =
    try {
      // as in the JDK, a plain (wrapping) multiplication: no ArithmeticException is ever thrown
      val stamp = new Timestamp(instant.getEpochSecond() * 1000L)
      stamp.setNanosUnchecked(instant.getNano())
      stamp
    } catch {
      case ex: ArithmeticException => throw new IllegalArgumentException(ex)
    }
}
