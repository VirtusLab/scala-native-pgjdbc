/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

import java.time.{Instant, LocalTime}

import SqlDateTimeSupport.{HOURS, MINUTES, SECONDS}

/** Scala Native: `java.sql.Time` with the JDK 17 behaviour.
  *
  * A thin wrapper around `java.util.Date` that JDBC identifies as an SQL `TIME` value. The date components
  * should be set to the "zero epoch" value of January 1, 1970 and should not be accessed. The time fields are
  * those of the default time zone current at the time of the call.
  */
@SerialVersionUID(8397324403548013681L)
class Time(time: Long) extends java.util.Date(time) {

  /** Constructs a `Time` object for the given local time on January 1, 1970.
    *
    * @param hour
    *   0 to 23
    * @param minute
    *   0 to 59
    * @param second
    *   0 to 59
    */
  @deprecated("Use the constructor that takes a milliseconds value in place of this constructor", "1.2")
  def this(hour: Int, minute: Int, second: Int) =
    this(SqlDateTimeSupport.toMillis(70, 0, 1, hour, minute, second))

  /** Sets a `Time` object using a milliseconds time value. */
  override def setTime(time: Long): Unit = super.setTime(time)

  /** Formats a time in JDBC time escape format, hh:mm:ss. */
  override def toString(): String = {
    val f = SqlDateTimeSupport.fields(getTime())
    val hour = f(HOURS)
    val minute = f(MINUTES)
    val second = f(SECONDS)

    val buf = new scala.Array[Char](8)
    SqlDateTimeSupport.formatDecimalInt(hour, buf, 0, 2)
    buf(2) = ':'
    SqlDateTimeSupport.formatDecimalInt(minute, buf, 3, 2)
    buf(5) = ':'
    SqlDateTimeSupport.formatDecimalInt(second, buf, 6, 2)
    new String(buf)
  }

  // The deprecated java.util.Date time accessors (missing from Scala Native's javalib).

  @deprecated("As of JDK version 1.1", "1.1")
  override def getHours(): Int = SqlDateTimeSupport.field(getTime(), HOURS)

  @deprecated("As of JDK version 1.1", "1.1")
  override def getMinutes(): Int = SqlDateTimeSupport.field(getTime(), MINUTES)

  @deprecated("As of JDK version 1.1", "1.1")
  override def getSeconds(): Int = SqlDateTimeSupport.field(getTime(), SECONDS)

  @deprecated("As of JDK version 1.1", "1.1")
  override def setHours(hours: Int): Unit =
    super.setTime(SqlDateTimeSupport.withField(getTime(), HOURS, hours))

  @deprecated("As of JDK version 1.1", "1.1")
  override def setMinutes(minutes: Int): Unit =
    super.setTime(SqlDateTimeSupport.withField(getTime(), MINUTES, minutes))

  @deprecated("As of JDK version 1.1", "1.1")
  override def setSeconds(seconds: Int): Unit =
    super.setTime(SqlDateTimeSupport.withField(getTime(), SECONDS, seconds))

  // Override all the date operations inherited from java.util.Date;

  /** This method is deprecated and should not be used because SQL `TIME` values do not have a year
    * component.
    *
    * @throws IllegalArgumentException
    *   if this method is invoked
    */
  @deprecated("As of JDK version 1.1", "1.2")
  override def getYear(): Int = throw new IllegalArgumentException()

  /** @throws IllegalArgumentException
    *   if this method is invoked
    */
  @deprecated("As of JDK version 1.1", "1.2")
  override def getMonth(): Int = throw new IllegalArgumentException()

  /** @throws IllegalArgumentException
    *   if this method is invoked
    */
  @deprecated("As of JDK version 1.1", "1.2")
  override def getDay(): Int = throw new IllegalArgumentException()

  /** @throws IllegalArgumentException
    *   if this method is invoked
    */
  @deprecated("As of JDK version 1.1", "1.2")
  override def getDate(): Int = throw new IllegalArgumentException()

  /** @throws IllegalArgumentException
    *   if this method is invoked
    */
  @deprecated("As of JDK version 1.1", "1.2")
  override def setYear(i: Int): Unit = throw new IllegalArgumentException()

  /** @throws IllegalArgumentException
    *   if this method is invoked
    */
  @deprecated("As of JDK version 1.1", "1.2")
  override def setMonth(i: Int): Unit = throw new IllegalArgumentException()

  /** @throws IllegalArgumentException
    *   if this method is invoked
    */
  @deprecated("As of JDK version 1.1", "1.2")
  override def setDate(i: Int): Unit = throw new IllegalArgumentException()

  /** Converts this `Time` object to a `LocalTime`. The conversion keeps the hour, minute and second fields
    * only; the fraction of a second is dropped.
    */
  @annotation.nowarn("cat=deprecation")
  def toLocalTime(): LocalTime = LocalTime.of(getHours(), getMinutes(), getSeconds())

  /** This method always throws an UnsupportedOperationException and should not be used because SQL `Time`
    * values do not have a date component.
    */
  override def toInstant(): Instant = throw new UnsupportedOperationException()

  // Scala Native: javalib's java.util.Date.clone returns a plain java.util.Date; the JDK keeps the class.
  override def clone(): Object = new Time(getTime())
}

object Time {

  /** Converts a string in JDBC time escape format to a `Time` value.
    *
    * @param s
    *   time in format "hh:mm:ss"
    * @throws IllegalArgumentException
    *   if the date given is not in the JDBC time escape format (hh:mm:ss)
    */
  @annotation.nowarn("cat=deprecation")
  def valueOf(s: String): Time = {
    if (s == null) throw new IllegalArgumentException()

    val firstColon = s.indexOf(':')
    val secondColon = s.indexOf(':', firstColon + 1)
    val len = s.length()
    if (firstColon > 0 && secondColon > 0 && secondColon < len - 1) {
      val hour = SqlDateTimeSupport.parseInt(s, 0, firstColon)
      val minute = SqlDateTimeSupport.parseInt(s, firstColon + 1, secondColon)
      val second = SqlDateTimeSupport.parseInt(s, secondColon + 1, len)
      new Time(hour, minute, second)
    } else {
      throw new IllegalArgumentException()
    }
  }

  /** Obtains an instance of `Time` from a `LocalTime` object with the same hour, minute and second time
    * value as the given `LocalTime`. The nanosecond field from `LocalTime` is not part of the newly created
    * `Time` object and thus is lost.
    *
    * @throws NullPointerException
    *   if `time` is null
    */
  @annotation.nowarn("cat=deprecation")
  def valueOf(time: LocalTime): Time = new Time(time.getHour(), time.getMinute(), time.getSecond())
}
