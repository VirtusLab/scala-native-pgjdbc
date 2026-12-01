/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.sql.SQLException
import java.util.{Calendar, Date, Locale, StringTokenizer}

/** This implements a class that handles the PostgreSQL interval type.
  */
class PGInterval extends PGobject with Cloneable {

  `type` = "interval"

  private var years: Int = 0
  private var months: Int = 0
  private var days: Int = 0
  private var hours: Int = 0
  private var minutes: Int = 0
  private var wholeSeconds: Int = 0
  private var microSeconds: Int = 0
  private var _isNull: Boolean = false

  override def isNull(): Boolean = _isNull

  /** Initialize a interval with a given interval string representation.
    *
    * @param value
    *   String represented interval (e.g. '3 years 2 mons')
    * @throws SQLException
    *   Is thrown if the string representation has an unknown format
    */
  @throws[SQLException]
  def this(value: String) = {
    this()
    setValue(value)
  }

  /** Initializes all values of this interval to the specified values.
    */
  def this(
      years: Int,
      months: Int,
      days: Int,
      hours: Int,
      minutes: Int,
      seconds: Double
  ) = {
    this()
    setValue(years, months, days, hours, minutes, seconds)
  }

  private def parseISO8601Format(value: String): Unit = {
    var number = 0
    var dateValue: String = null
    var timeValue: String | Null = null

    val hasTime = value.indexOf('T')
    if (hasTime > 0) {
      /* skip over the P */
      dateValue = value.substring(1, hasTime)
      timeValue = value.substring(hasTime + 1)
    } else {
      /* skip over the P */
      dateValue = value.substring(1)
    }

    var i = 0
    while (i < dateValue.length()) {
      val la = PGInterval.lookAhead(dateValue, i, "YMD")
      if (la > 0) {
        number = Integer.parseInt(dateValue.substring(i, la))
        if (dateValue.charAt(la) == 'Y') {
          setYears(number)
        } else if (dateValue.charAt(la) == 'M') {
          setMonths(number)
        } else if (dateValue.charAt(la) == 'D') {
          setDays(number)
        }
        i = la
      }
      i += 1
    }
    if (timeValue != null) {
      var j = 0
      while (j < timeValue.length()) {
        val la = PGInterval.lookAhead(timeValue, j, "HMS")
        if (la > 0) {
          if (timeValue.charAt(la) == 'H') {
            setHours(Integer.parseInt(timeValue.substring(j, la)))
          } else if (timeValue.charAt(la) == 'M') {
            setMinutes(Integer.parseInt(timeValue.substring(j, la)))
          } else if (timeValue.charAt(la) == 'S') {
            setSeconds(java.lang.Double.parseDouble(timeValue.substring(j, la)))
          }
          j = la
        }
        j += 1
      }
    }
  }

  /** Sets a interval string represented value to this instance. This method
    * only recognize the format, that Postgres returns - not all input formats
    * are supported (e.g. '1 yr 2 m 3 s').
    *
    * @param value
    *   String represented interval (e.g. '3 years 2 mons')
    * @throws SQLException
    *   Is thrown if the string representation has an unknown format
    */
  @throws[SQLException]
  override def setValue(value: String | Null): Unit = {
    _isNull = value == null
    if (value == null) {
      setValue(0, 0, 0, 0, 0, 0)
      _isNull = true
      return
    }
    val postgresFormat = !value.startsWith("@")
    if (value.startsWith("P")) {
      parseISO8601Format(value)
      return
    }
    // Just a simple '0'
    if (!postgresFormat && value.length() == 3 && value.charAt(2) == '0') {
      setValue(0, 0, 0, 0, 0, 0.0)
      return
    }

    var years = 0
    var months = 0
    var days = 0
    var hours = 0
    var minutes = 0
    var seconds: Double = 0

    var mutValue = value
    try {
      var valueToken: String | Null = null

      mutValue = mutValue.replace('+', ' ').replace('@', ' ')
      mutValue = mutValue.toLowerCase(Locale.ROOT)
      val st = new StringTokenizer(mutValue)
      var i = 1
      while (st.hasMoreTokens()) {
        val token = st.nextToken()

        if ((i & 1) == 1) {
          val endHours = token.indexOf(':')
          if (endHours == -1) {
            valueToken = token
          } else {
            // This handles hours, minutes, seconds and microseconds for
            // ISO intervals
            val offset = if (token.charAt(0) == '-') 1 else 0

            hours =
              PGInterval.nullSafeIntGet(token.substring(offset + 0, endHours))
            minutes = PGInterval.nullSafeIntGet(
              token.substring(endHours + 1, endHours + 3)
            )

            // Pre 7.4 servers do not put second information into the results
            // unless it is non-zero.
            val endMinutes = token.indexOf(':', endHours + 1)
            if (endMinutes != -1) {
              seconds =
                PGInterval.nullSafeDoubleGet(token.substring(endMinutes + 1))
            }

            if (offset == 1) {
              hours = -hours
              minutes = -minutes
              seconds = -seconds
            }

            valueToken = null
          }
        } else {
          // This handles years, months, days for both, ISO and
          // Non-ISO intervals. Hours, minutes, seconds and microseconds
          // are handled for Non-ISO intervals here.

          if (token.startsWith("year")) {
            years = PGInterval.nullSafeIntGet(valueToken)
          } else if (token.startsWith("mon")) {
            months = PGInterval.nullSafeIntGet(valueToken)
          } else if (token.startsWith("day")) {
            days = PGInterval.nullSafeIntGet(valueToken)
          } else if (token.startsWith("hour")) {
            hours = PGInterval.nullSafeIntGet(valueToken)
          } else if (token.startsWith("min")) {
            minutes = PGInterval.nullSafeIntGet(valueToken)
          } else if (token.startsWith("sec")) {
            seconds = PGInterval.nullSafeDoubleGet(valueToken)
          }
        }
        i += 1
      }
    } catch {
      case e: NumberFormatException =>
        throw new PSQLException(
          GT.tr("Conversion of interval failed"),
          PSQLState.NUMERIC_CONSTANT_OUT_OF_RANGE,
          e
        )
    }

    if (!postgresFormat && mutValue.endsWith("ago")) {
      // Inverse the leading sign
      setValue(-years, -months, -days, -hours, -minutes, -seconds)
    } else {
      setValue(years, months, days, hours, minutes, seconds)
    }
  }

  /** Set all values of this interval to the specified values.
    */
  def setValue(
      years: Int,
      months: Int,
      days: Int,
      hours: Int,
      minutes: Int,
      seconds: Double
  ): Unit = {
    setYears(years)
    setMonths(months)
    setDays(days)
    setHours(hours)
    setMinutes(minutes)
    setSeconds(seconds)
  }

  /** Returns the stored interval information as a string.
    *
    * @return
    *   String represented interval
    */
  override def getValue(): String | Null = {
    if (_isNull) {
      return null
    }

    // See https://github.com/pgjdbc/pgjdbc/pull/3866 for the justification
    // It looks like any attempt to estimate the buffer size causes noticeable slowdown
    val sb = new java.lang.StringBuilder(64)
    PGInterval.appendUnit(sb, years, " years")
    PGInterval.appendUnit(sb, months, " mons")
    PGInterval.appendUnit(sb, days, " days")
    PGInterval.appendUnit(sb, hours, " hours")
    PGInterval.appendUnit(sb, minutes, " mins")

    if (sb.length() == 0 || wholeSeconds != 0 || microSeconds != 0) {
      if (sb.length() > 0) {
        sb.append(' ')
      }
      if (wholeSeconds < 0 || microSeconds < 0) {
        // E.g. -0.73 has wholeSeconds==0, so we need to check micros as well
        sb.append('-')
      }
      sb.append(Math.abs(wholeSeconds))

      if (microSeconds != 0) {
        sb.append('.')
        val microsStart = sb.length() // including
        // Add microseconds
        sb.append(Math.abs(microSeconds))
        var microsEnd = sb.length() // excluding
        val prefixZeros = 6 - (microsEnd - microsStart)
        // Remove trailing zeros
        while (sb.charAt(microsEnd - 1) == '0' && microsEnd > microsStart) {
          microsEnd -= 1
        }
        sb.setLength(microsEnd)
        // Add missing leading zeros
        sb.insert(microsStart, "000000", 0, prefixZeros)
      }

      sb.append(" secs")
    }
    sb.toString()
  }

  def getYears(): Int = years

  def setYears(years: Int): Unit = {
    _isNull = false
    this.years = years
  }

  def getMonths(): Int = months

  def setMonths(months: Int): Unit = {
    _isNull = false
    this.months = months
  }

  def getDays(): Int = days

  def setDays(days: Int): Unit = {
    _isNull = false
    this.days = days
  }

  def getHours(): Int = hours

  def setHours(hours: Int): Unit = {
    _isNull = false
    this.hours = hours
  }

  def getMinutes(): Int = minutes

  def setMinutes(minutes: Int): Unit = {
    _isNull = false
    this.minutes = minutes
  }

  def getSeconds(): Double =
    wholeSeconds + microSeconds.toDouble / PGInterval.MICROS_IN_SECOND

  def getWholeSeconds(): Int = wholeSeconds

  def getMicroSeconds(): Int = microSeconds

  def setSeconds(seconds: Double): Unit = {
    _isNull = false

    val micros = seconds * PGInterval.MICROS_IN_SECOND
    if (micros > Long.MaxValue || micros < Long.MinValue) {
      throw new IllegalArgumentException(
        "Number of seconds should be within Long.MIN_VALUE/1000000...Long.MAX_VALUE/1000000"
      )
    }
    val totalMicros = Math.round(micros)
    wholeSeconds = (totalMicros / PGInterval.MICROS_IN_SECOND).toInt
    microSeconds = (totalMicros % PGInterval.MICROS_IN_SECOND).toInt
  }

  /** Rolls this interval on a given calendar.
    */
  def add(cal: Calendar): Unit = {
    if (_isNull) {
      return
    }

    val milliseconds = (microSeconds + (if (microSeconds < 0) -500
                                        else 500)) / 1000 + wholeSeconds * 1000

    cal.add(Calendar.MILLISECOND, milliseconds)
    cal.add(Calendar.MINUTE, getMinutes())
    cal.add(Calendar.HOUR, getHours())
    cal.add(Calendar.DAY_OF_MONTH, getDays())
    cal.add(Calendar.MONTH, getMonths())
    cal.add(Calendar.YEAR, getYears())
  }

  /** Rolls this interval on a given date.
    */
  def add(date: Date): Unit = {
    if (_isNull) {
      return
    }
    val cal = Calendar.getInstance()
    cal.setTime(date)
    add(cal)
    date.setTime(cal.getTime().getTime())
  }

  /** Add this interval's value to the passed interval.
    */
  def add(interval: PGInterval): Unit = {
    if (_isNull || interval.isNull()) {
      return
    }
    interval.setYears(interval.getYears() + getYears())
    interval.setMonths(interval.getMonths() + getMonths())
    interval.setDays(interval.getDays() + getDays())
    interval.setHours(interval.getHours() + getHours())
    interval.setMinutes(interval.getMinutes() + getMinutes())
    interval.setSeconds(interval.getSeconds() + getSeconds())
  }

  /** Scale this interval by an integer factor.
    */
  def scale(factor: Int): Unit = {
    if (_isNull) {
      return
    }
    setYears(factor * getYears())
    setMonths(factor * getMonths())
    setDays(factor * getDays())
    setHours(factor * getHours())
    setMinutes(factor * getMinutes())
    setSeconds(factor * getSeconds())
  }

  override def equals(obj: Any): Boolean = {
    if (obj == null) {
      return false
    }

    if (obj.asInstanceOf[AnyRef] eq this) {
      return true
    }

    obj match {
      case pgi: PGInterval =>
        if (_isNull) pgi.isNull()
        else if (pgi.isNull()) false
        else
          pgi.years == years
          && pgi.months == months
          && pgi.days == days
          && pgi.hours == hours
          && pgi.minutes == minutes
          && pgi.wholeSeconds == wholeSeconds
          && pgi.microSeconds == microSeconds
      case _ => false
    }
  }

  override def hashCode(): Int = {
    if (_isNull) {
      return 0
    }
    (((((((8 * 31 + microSeconds) * 31 + wholeSeconds) * 31 + minutes) * 31 + hours) * 31
      + days) * 31 + months) * 31 + years) * 31
  }

  @throws[CloneNotSupportedException]
  override def clone(): AnyRef = super.clone()
}

object PGInterval {

  private val MICROS_IN_SECOND: Int = 1000000

  private def lookAhead(value: String, position: Int, find: String): Int = {
    val tokens = find.toCharArray()
    var found = -1

    var i = 0
    while (i < tokens.length) {
      found = value.indexOf(tokens(i).toInt, position)
      if (found > 0) {
        return found
      }
      i += 1
    }
    found
  }

  private def appendUnit(
      sb: java.lang.StringBuilder,
      value: Int,
      unit: String
  ): Unit = {
    if (value == 0) {
      return
    }
    if (sb.length() > 0) {
      sb.append(' ')
    }
    sb.append(value).append(unit)
  }

  /** Returns integer value of value or 0 if value is null.
    */
  @throws[NumberFormatException]
  private def nullSafeIntGet(value: String | Null): Int =
    if (value == null) 0 else Integer.parseInt(value)

  /** Returns double value of value or 0 if value is null.
    */
  @throws[NumberFormatException]
  private def nullSafeDoubleGet(value: String | Null): Double =
    if (value == null) 0 else java.lang.Double.parseDouble(value)
}
