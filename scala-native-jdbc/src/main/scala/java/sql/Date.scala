/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

import java.time.{Instant, LocalDate}

import SqlDateTimeSupport.{DATE, DAY, MONTH, YEAR}

/** Scala Native: `java.sql.Date` with the JDK 17 behaviour.
  *
  * A thin wrapper around a millisecond value that JDBC identifies as an SQL `DATE`. The date fields are those
  * of the default time zone current at the time of the call; the time fields are not available.
  */
@SerialVersionUID(1511598038487230103L)
class Date(date: Long) extends java.util.Date(date) {

  /** Constructs a `Date` for local midnight of the given day.
    *
    * @param year
    *   the year minus 1900; must be 0 to 8099. (Note that 8099 is 9999 minus 1900.)
    * @param month
    *   0 to 11
    * @param day
    *   1 to 31
    */
  @deprecated("instead use the constructor Date(long date)", "1.2")
  def this(year: Int, month: Int, day: Int) =
    this(SqlDateTimeSupport.toMillis(year, month, day, 0, 0, 0))

  /** Sets an existing `Date` object using the given milliseconds time value. */
  override def setTime(date: Long): Unit = super.setTime(date)

  /** Formats a date in the date escape format yyyy-mm-dd. */
  override def toString(): String = {
    val f = SqlDateTimeSupport.fields(getTime())
    val year = f(YEAR) + 1900
    val month = f(MONTH) + 1
    val day = f(DATE)

    val buf = new scala.Array[Char](10)
    SqlDateTimeSupport.formatDecimalInt(year, buf, 0, 4)
    buf(4) = '-'
    SqlDateTimeSupport.formatDecimalInt(month, buf, 5, 2)
    buf(7) = '-'
    SqlDateTimeSupport.formatDecimalInt(day, buf, 8, 2)
    new String(buf)
  }

  // The deprecated java.util.Date date accessors (missing from Scala Native's javalib).

  @deprecated("As of JDK version 1.1", "1.1")
  override def getYear(): Int = SqlDateTimeSupport.field(getTime(), YEAR)

  @deprecated("As of JDK version 1.1", "1.1")
  override def getMonth(): Int = SqlDateTimeSupport.field(getTime(), MONTH)

  @deprecated("As of JDK version 1.1", "1.1")
  override def getDate(): Int = SqlDateTimeSupport.field(getTime(), DATE)

  @deprecated("As of JDK version 1.1", "1.1")
  override def getDay(): Int = SqlDateTimeSupport.field(getTime(), DAY)

  @deprecated("As of JDK version 1.1", "1.1")
  override def setYear(year: Int): Unit =
    super.setTime(SqlDateTimeSupport.withField(getTime(), YEAR, year))

  @deprecated("As of JDK version 1.1", "1.1")
  override def setMonth(month: Int): Unit =
    super.setTime(SqlDateTimeSupport.withField(getTime(), MONTH, month))

  @deprecated("As of JDK version 1.1", "1.1")
  override def setDate(date: Int): Unit =
    super.setTime(SqlDateTimeSupport.withField(getTime(), DATE, date))

  // Override all the time operations inherited from java.util.Date;

  /** This method is deprecated and should not be used because SQL Date values do not have a time component.
    *
    * @throws IllegalArgumentException
    *   if this method is invoked
    */
  @deprecated("As of JDK version 1.1", "1.2")
  override def getHours(): Int = throw new IllegalArgumentException()

  /** @throws IllegalArgumentException
    *   if this method is invoked
    */
  @deprecated("As of JDK version 1.1", "1.2")
  override def getMinutes(): Int = throw new IllegalArgumentException()

  /** @throws IllegalArgumentException
    *   if this method is invoked
    */
  @deprecated("As of JDK version 1.1", "1.2")
  override def getSeconds(): Int = throw new IllegalArgumentException()

  /** @throws IllegalArgumentException
    *   if this method is invoked
    */
  @deprecated("As of JDK version 1.1", "1.2")
  override def setHours(i: Int): Unit = throw new IllegalArgumentException()

  /** @throws IllegalArgumentException
    *   if this method is invoked
    */
  @deprecated("As of JDK version 1.1", "1.2")
  override def setMinutes(i: Int): Unit = throw new IllegalArgumentException()

  /** @throws IllegalArgumentException
    *   if this method is invoked
    */
  @deprecated("As of JDK version 1.1", "1.2")
  override def setSeconds(i: Int): Unit = throw new IllegalArgumentException()

  /** Converts this `Date` object to a `LocalDate` with the same year, month and day of month. */
  @annotation.nowarn("cat=deprecation")
  def toLocalDate(): LocalDate = LocalDate.of(getYear() + 1900, getMonth() + 1, getDate())

  /** This method always throws an UnsupportedOperationException and should not be used because SQL `Date`
    * values do not have a time component.
    */
  override def toInstant(): Instant = throw new UnsupportedOperationException()

  // Scala Native: javalib's java.util.Date.clone returns a plain java.util.Date; the JDK keeps the class.
  override def clone(): Object = new Date(getTime())
}

object Date {

  /** Converts a string in JDBC date escape format to a `Date` value.
    *
    * @param s
    *   a `String` object representing a date in the format "yyyy-[m]m-[d]d". The leading zero for `mm` and
    *   `dd` may also be omitted.
    * @throws IllegalArgumentException
    *   if the date given is not in the JDBC date escape format (yyyy-[m]m-[d]d)
    */
  @annotation.nowarn("cat=deprecation")
  def valueOf(s: String): Date = {
    if (s == null) throw new IllegalArgumentException()
    val YEAR_LENGTH = 4
    val MONTH_LENGTH = 2
    val DAY_LENGTH = 2
    val MAX_MONTH = 12
    val MAX_DAY = 31
    var d: Date = null

    val firstDash = s.indexOf('-')
    val secondDash = s.indexOf('-', firstDash + 1)
    val len = s.length()

    if ((firstDash > 0) && (secondDash > 0) && (secondDash < len - 1)) {
      if (
        firstDash == YEAR_LENGTH &&
        (secondDash - firstDash > 1 && secondDash - firstDash <= MONTH_LENGTH + 1) &&
        (len - secondDash > 1 && len - secondDash <= DAY_LENGTH + 1)
      ) {
        val year = SqlDateTimeSupport.parseInt(s, 0, firstDash)
        val month = SqlDateTimeSupport.parseInt(s, firstDash + 1, secondDash)
        val day = SqlDateTimeSupport.parseInt(s, secondDash + 1, len)

        if ((month >= 1 && month <= MAX_MONTH) && (day >= 1 && day <= MAX_DAY)) {
          d = new Date(year - 1900, month - 1, day)
        }
      }
    }
    if (d == null) throw new IllegalArgumentException()
    d
  }

  /** Obtains an instance of `Date` from a `LocalDate` object with the same year, month and day of month
    * value as the given `LocalDate`.
    *
    * @throws NullPointerException
    *   if `date` is null
    */
  @annotation.nowarn("cat=deprecation")
  def valueOf(date: LocalDate): Date =
    new Date(date.getYear() - 1900, date.getMonthValue() - 1, date.getDayOfMonth())
}
