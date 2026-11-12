/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.core.Provider

import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.sql.{Date => SqlDate, Time => SqlTime, Timestamp => SqlTimestamp}
import java.sql.SQLException
import java.time.{
  LocalDate,
  LocalDateTime,
  LocalTime,
  OffsetDateTime,
  OffsetTime
}
import java.util.{Calendar, GregorianCalendar, TimeZone}

// TODO: Full implementation in a later wave. Forward declaration for
// BaseConnection / ArrayDecoding / ArrayEncoding / PgResultSet.
class TimestampUtils(
    usesDouble: Boolean,
    timeZoneProvider: Provider[TimeZone]
) {

  def this() = this(false, null.asInstanceOf[Provider[TimeZone]])

  private def nyi(name: String): Nothing =
    throw new UnsupportedOperationException(
      s"TimestampUtils.$name not yet implemented"
    )

  // ---------- Calendar / TZ helpers ----------

  def hasFastDefaultTimeZone(): Boolean = nyi("hasFastDefaultTimeZone")

  def getSharedCalendar(timeZone: TimeZone | Null): Calendar =
    nyi("getSharedCalendar")

  // ---------- toDate / toTime / toTimestamp (Calendar + string/bytes) ----------

  @throws[SQLException]
  def toDate(cal: Calendar | Null, s: String | Null): SqlDate | Null = {
    if (s == null) return null
    val str = s.nn.trim()
    try {
      val parts = splitDateTimeParts(str)
      val datePart = parts._1
      val date = LocalDate.parse(datePart)
      val tz = effectiveTimeZone(cal)
      val cc = new GregorianCalendar(tz)
      cc.clear()
      cc.set(date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth(), 0, 0, 0)
      cc.set(Calendar.MILLISECOND, 0)
      new SqlDate(cc.getTimeInMillis())
    } catch {
      case e: Exception =>
        throw new PSQLException(
          GT.tr("Bad value for type {0} : {1}", "date", str),
          PSQLState.BAD_DATETIME_FORMAT,
          e
        )
    }
  }

  @throws[SQLException]
  def toDate(cal: Calendar | Null, value: Array[Byte] | Null): SqlDate | Null =
    nyi("toDate(bytes)")

  @throws[SQLException]
  def toTime(cal: Calendar | Null, s: String | Null): SqlTime | Null = {
    if (s == null) return null
    val str = s.nn.trim()
    try {
      // Accept "HH:mm:ss[.fff]" optionally with date prefix we discard
      val timePart = extractTimePart(str)
      val lt = LocalTime.parse(timePart)
      val tz = effectiveTimeZone(cal)
      val cc = new GregorianCalendar(tz)
      cc.clear()
      cc.set(1970, 0, 1, lt.getHour(), lt.getMinute(), lt.getSecond())
      cc.set(Calendar.MILLISECOND, lt.getNano() / 1_000_000)
      new SqlTime(cc.getTimeInMillis())
    } catch {
      case e: Exception =>
        throw new PSQLException(
          GT.tr("Bad value for type {0} : {1}", "time", str),
          PSQLState.BAD_DATETIME_FORMAT,
          e
        )
    }
  }

  @throws[SQLException]
  def toTime(cal: Calendar | Null, value: Array[Byte] | Null): SqlTime | Null =
    nyi("toTime(bytes)")

  @throws[SQLException]
  def toTimestamp(
      cal: Calendar | Null,
      s: String | Null
  ): SqlTimestamp | Null = {
    if (s == null) return null
    val str = s.nn.trim()
    try {
      val (datePart, timePartOpt) = splitDateTimeParts(str)
      val date = LocalDate.parse(datePart)
      val (hour, minute, second, nanos) = timePartOpt match {
        case Some(tp) =>
          val lt = LocalTime.parse(tp)
          (lt.getHour(), lt.getMinute(), lt.getSecond(), lt.getNano())
        case None => (0, 0, 0, 0)
      }
      val tz = effectiveTimeZone(cal)
      val cc = new GregorianCalendar(tz)
      cc.clear()
      cc.set(date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth(), hour, minute, second)
      cc.set(Calendar.MILLISECOND, 0)
      val ts = new SqlTimestamp(cc.getTimeInMillis())
      ts.setNanos(nanos)
      ts
    } catch {
      case e: Exception =>
        throw new PSQLException(
          GT.tr("Bad value for type {0} : {1}", "timestamp", str),
          PSQLState.BAD_DATETIME_FORMAT,
          e
        )
    }
  }

  @throws[SQLException]
  def toTimestamp(
      cal: Calendar | Null,
      value: Array[Byte] | Null
  ): SqlTimestamp | Null =
    nyi("toTimestamp(bytes)")

  // ---------- Binary decoders ----------

  @throws[SQLException]
  def toDateBin(tz: TimeZone | Null, value: Array[Byte]): SqlDate | Null =
    nyi("toDateBin")

  @throws[SQLException]
  def toTimeBin(tz: TimeZone | Null, value: Array[Byte]): SqlTime | Null =
    nyi("toTimeBin")

  @throws[SQLException]
  def toTimestampBin(
      tz: TimeZone | Null,
      value: Array[Byte],
      timestamptz: Boolean
  ): SqlTimestamp =
    nyi("toTimestampBin")

  // ---------- convertToDate / convertToTime ----------

  def convertToDate(millis: Long, tz: TimeZone | Null): SqlDate | Null =
    nyi("convertToDate")

  def convertToTime(millis: Long, tz: TimeZone): SqlTime =
    nyi("convertToTime")

  // ---------- java.time.* conversions ----------

  @throws[SQLException]
  def toLocalDate(bytes: Array[Byte] | Null): LocalDate | Null =
    nyi("toLocalDate(bytes)")

  @throws[SQLException]
  def toLocalDateBin(bytes: Array[Byte]): LocalDate =
    nyi("toLocalDateBin")

  @throws[SQLException]
  def toLocalTime(s: String | Null): LocalTime | Null =
    nyi("toLocalTime")

  @throws[SQLException]
  def toLocalTimeBin(bytes: Array[Byte]): LocalTime =
    nyi("toLocalTimeBin")

  @throws[SQLException]
  def toLocalDateTime(s: String | Null): LocalDateTime | Null =
    nyi("toLocalDateTime")

  @throws[SQLException]
  def toLocalDateTime(bytes: Array[Byte] | Null): LocalDateTime | Null =
    nyi("toLocalDateTime(bytes)")

  @throws[SQLException]
  def toLocalDateTimeBin(bytes: Array[Byte]): LocalDateTime =
    nyi("toLocalDateTimeBin")

  @throws[SQLException]
  def toOffsetDateTime(s: String | Null): OffsetDateTime | Null =
    nyi("toOffsetDateTime")

  @throws[SQLException]
  def toOffsetDateTime(bytes: Array[Byte]): OffsetDateTime =
    nyi("toOffsetDateTime(bytes)")

  @throws[SQLException]
  def toOffsetDateTimeBin(bytes: Array[Byte]): OffsetDateTime =
    nyi("toOffsetDateTimeBin")

  @throws[SQLException]
  def toOffsetTime(s: String | Null): OffsetTime | Null =
    nyi("toOffsetTime")

  @throws[SQLException]
  def toOffsetTime(bytes: Array[Byte]): OffsetTime =
    nyi("toOffsetTime(bytes)")

  @throws[SQLException]
  def toOffsetTimeBin(bytes: Array[Byte]): OffsetTime =
    nyi("toOffsetTimeBin")

  // ---------- toString overloads ----------

  def toString(cal: Calendar | Null, x: SqlTimestamp): String = {
    val tz = effectiveTimeZone(cal)
    val cc = new GregorianCalendar(tz)
    cc.setTimeInMillis(x.getTime())
    val year = cc.get(Calendar.YEAR)
    val era = cc.get(Calendar.ERA)
    val month = cc.get(Calendar.MONTH) + 1
    val day = cc.get(Calendar.DAY_OF_MONTH)
    val hour = cc.get(Calendar.HOUR_OF_DAY)
    val minute = cc.get(Calendar.MINUTE)
    val second = cc.get(Calendar.SECOND)
    val sb = new StringBuilder(32)
    appendYear(sb, year, era)
    sb.append('-')
    append2(sb, month)
    sb.append('-')
    append2(sb, day)
    sb.append(' ')
    append2(sb, hour)
    sb.append(':')
    append2(sb, minute)
    sb.append(':')
    append2(sb, second)
    appendNanos(sb, x.getNanos())
    appendEraSuffix(sb, era)
    sb.toString()
  }

  def toString(cal: Calendar | Null, x: SqlDate): String = {
    val tz = effectiveTimeZone(cal)
    val cc = new GregorianCalendar(tz)
    cc.setTimeInMillis(x.getTime())
    val year = cc.get(Calendar.YEAR)
    val era = cc.get(Calendar.ERA)
    val month = cc.get(Calendar.MONTH) + 1
    val day = cc.get(Calendar.DAY_OF_MONTH)
    val sb = new StringBuilder(16)
    appendYear(sb, year, era)
    sb.append('-')
    append2(sb, month)
    sb.append('-')
    append2(sb, day)
    appendEraSuffix(sb, era)
    sb.toString()
  }

  def toString(cal: Calendar | Null, x: SqlTime): String = {
    val tz = effectiveTimeZone(cal)
    val cc = new GregorianCalendar(tz)
    cc.setTimeInMillis(x.getTime())
    val hour = cc.get(Calendar.HOUR_OF_DAY)
    val minute = cc.get(Calendar.MINUTE)
    val second = cc.get(Calendar.SECOND)
    val millis = cc.get(Calendar.MILLISECOND)
    val sb = new StringBuilder(16)
    append2(sb, hour)
    sb.append(':')
    append2(sb, minute)
    sb.append(':')
    append2(sb, second)
    if (millis != 0) appendNanos(sb, millis * 1_000_000)
    sb.toString()
  }

  def toString(localDate: LocalDate | Null): String =
    nyi("toString(LocalDate)")

  def toString(localTime: LocalTime | Null): String =
    nyi("toString(LocalTime)")

  def toString(localDateTime: LocalDateTime | Null): String =
    nyi("toString(LocalDateTime)")

  @throws[SQLException]
  def toStringOffsetTimeBin(value: Array[Byte]): String =
    nyi("toStringOffsetTimeBin")

  @throws[SQLException]
  def toStringOffsetDateTime(value: Array[Byte]): String =
    nyi("toStringOffsetDateTime")

  // ---------- Minimal parsing/formatting helpers (text-format only) ----------

  private def effectiveTimeZone(cal: Calendar | Null): TimeZone = {
    if (cal != null) cal.nn.getTimeZone().nn
    else if (timeZoneProvider != null) {
      val tz = timeZoneProvider.get()
      if (tz != null) tz.nn else TimeZone.getDefault().nn
    } else TimeZone.getDefault().nn
  }

  /** Split a Postgres text-format timestamp into (datePart, optional timePart).
    * Strips trailing timezone/BC suffix and fractional-second validation.
    */
  private def splitDateTimeParts(s: String): (String, Option[String]) = {
    // Strip trailing " BC" / " AD"
    var body = s
    if (body.endsWith(" BC") || body.endsWith(" AD")) body = body.substring(0, body.length - 3)
    val spaceIdx = body.indexOf(' ')
    if (spaceIdx < 0) {
      (body, None)
    } else {
      val datePart = body.substring(0, spaceIdx)
      val timePart = stripTimeZone(body.substring(spaceIdx + 1))
      (datePart, Some(timePart))
    }
  }

  private def extractTimePart(s: String): String = {
    val spaceIdx = s.indexOf(' ')
    val raw = if (spaceIdx >= 0) s.substring(spaceIdx + 1) else s
    stripTimeZone(raw)
  }

  /** Strip trailing timezone offset like "+02", "+02:00", "-05:30:00", or "Z". */
  private def stripTimeZone(t: String): String = {
    if (t.isEmpty) return t
    // Find last '+' or '-' after position 0 (after at least HH:MM portion)
    var i = t.length - 1
    while (i > 2) {
      val c = t.charAt(i)
      if (c == '+' || c == '-') return t.substring(0, i)
      i -= 1
    }
    if (t.endsWith("Z")) t.substring(0, t.length - 1) else t
  }

  private def append2(sb: StringBuilder, v: Int): Unit = {
    if (v < 10) sb.append('0')
    sb.append(v)
  }

  private def appendYear(sb: StringBuilder, year: Int, era: Int): Unit = {
    val y = if (era == GregorianCalendar.BC) year - 1 else year
    val yAbs = math.abs(y)
    if (yAbs < 1000) {
      if (yAbs < 100) sb.append('0')
      if (yAbs < 10) sb.append('0')
      if (yAbs < 1) sb.append('0')
    }
    sb.append(yAbs)
  }

  private def appendEraSuffix(sb: StringBuilder, era: Int): Unit =
    if (era == GregorianCalendar.BC) sb.append(" BC")

  private def appendNanos(sb: StringBuilder, nanos: Int): Unit = {
    if (nanos == 0) return
    sb.append('.')
    val s = f"$nanos%09d"
    // Trim trailing zeros
    var end = s.length
    while (end > 1 && s.charAt(end - 1) == '0') end -= 1
    sb.append(s.substring(0, end))
  }
}
