/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

import java.util.{Calendar, GregorianCalendar, TimeZone}

/** Scala Native: the parts of the deprecated `java.util.Date` field API that `java.sql.Date`, `Time` and
  * `Timestamp` build on.
  *
  * Scala Native's javalib `java.util.Date` omits the deprecated constructors and the `getYear`..`getSeconds`
  * / `setYear`..`setSeconds` accessors. As in the JDK, the fields are those of the (Julian/Gregorian)
  * calendar in the default time zone current at the time of the call, so they are computed here with the
  * JDK-faithful `GregorianCalendar` shim and `TimeZone.getDefault()`.
  */
private[sql] object SqlDateTimeSupport {

  /** Indexes into the array returned by [[fields]]. */
  final val YEAR = 0 // the year of the era minus 1900 (1 BC reads as 1 - 1900, as in the JDK)
  final val MONTH = 1 // 0-based
  final val DATE = 2 // day of month
  final val DAY = 3 // day of week, Sunday = 0
  final val HOURS = 4
  final val MINUTES = 5
  final val SECONDS = 6

  private def calendar(): GregorianCalendar = new GregorianCalendar(TimeZone.getDefault())

  private def setNormalizedYear(cal: Calendar, y: Int): Unit =
    if (y > 0) {
      cal.set(Calendar.ERA, GregorianCalendar.AD)
      cal.set(Calendar.YEAR, y)
    } else {
      cal.set(Calendar.ERA, GregorianCalendar.BC)
      cal.set(Calendar.YEAR, 1 - y)
    }

  /** The deprecated `java.util.Date` fields of `millis` in the current default zone.
    *
    * As in the JDK, the year getter reports the year of the era, not the proleptic year, while the
    * constructor and `setYear` take a proleptic year (`year + 1900 <= 0` is BC).
    */
  def fields(millis: Long): scala.Array[Int] = {
    val cal = calendar()
    cal.setTimeInMillis(millis)
    val r = new scala.Array[Int](7)
    r(YEAR) = cal.get(Calendar.YEAR) - 1900
    r(MONTH) = cal.get(Calendar.MONTH)
    r(DATE) = cal.get(Calendar.DAY_OF_MONTH)
    r(DAY) = cal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
    r(HOURS) = cal.get(Calendar.HOUR_OF_DAY)
    r(MINUTES) = cal.get(Calendar.MINUTE)
    r(SECONDS) = cal.get(Calendar.SECOND)
    r
  }

  def field(millis: Long, index: Int): Int = fields(millis)(index)

  /** `java.util.Date(year, month, date, hrs, min, sec)`: lenient local time in the current default zone. */
  def toMillis(year: Int, month: Int, date: Int, hrs: Int, min: Int, sec: Int): Long = {
    var y = year + 1900
    var m = month
    // month is 0-based; normalize it into the year first, as the JDK does
    if (m >= 12) {
      y += m / 12
      m %= 12
    } else if (m < 0) {
      y += Math.floorDiv(m, 12)
      m = Math.floorMod(m, 12)
    }
    val cal = calendar()
    cal.clear()
    setNormalizedYear(cal, y)
    cal.set(Calendar.MONTH, m)
    cal.set(Calendar.DAY_OF_MONTH, date)
    cal.set(Calendar.HOUR_OF_DAY, hrs)
    cal.set(Calendar.MINUTE, min)
    cal.set(Calendar.SECOND, sec)
    cal.getTimeInMillis()
  }

  /** The deprecated `java.util.Date` setters: replaces one local field of `millis`, normalizing leniently. */
  def withField(millis: Long, index: Int, value: Int): Long = {
    val cal = calendar()
    cal.setTimeInMillis(millis)
    index match {
      case YEAR    => setNormalizedYear(cal, value + 1900)
      case MONTH   => cal.set(Calendar.MONTH, value)
      case DATE    => cal.set(Calendar.DAY_OF_MONTH, value)
      case HOURS   => cal.set(Calendar.HOUR_OF_DAY, value)
      case MINUTES => cal.set(Calendar.MINUTE, value)
      case SECONDS => cal.set(Calendar.SECOND, value)
      case _       => throw new IllegalArgumentException(String.valueOf(index))
    }
    cal.getTimeInMillis()
  }

  /** The JDK's `java.sql.Date.formatDecimalInt`: writes exactly the `len` least significant decimal digits
    * of the non-negative `value` into `buf(offset until offset + len)`, zero-padded; wider values are
    * truncated (year 10000 of a `java.sql.Date` prints as "0000").
    */
  def formatDecimalInt(value: Int, buf: scala.Array[Char], offset: Int, len: Int): Unit = {
    var v = value
    var charPos = offset + len
    while (charPos > offset) {
      charPos -= 1
      buf(charPos) = ('0' + v % 10).toChar
      v /= 10
    }
  }

  /** `Integer.parseInt(s, begin, end, 10)` (javalib lacks the `CharSequence` overload). */
  def parseInt(s: String, begin: Int, end: Int): Int = Integer.parseInt(s.substring(begin, end))
}
