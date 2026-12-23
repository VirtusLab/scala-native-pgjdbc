/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.util.internal.Nullness.castNonNull

import org.postgresql.PGStatement
import org.postgresql.core.JavaVersion
import org.postgresql.core.Provider
import org.postgresql.util.ByteConverter
import org.postgresql.util.GT
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

import java.nio.charset.StandardCharsets
import java.sql.{Date => SqlDate}
import java.sql.SQLException
import java.sql.{Time => SqlTime}
import java.sql.{Timestamp => SqlTimestamp}
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.OffsetTime
import java.time.ZoneOffset
import java.time.chrono.IsoEra
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoField
import java.util.Arrays
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.HashMap
import java.util.Objects
import java.util.TimeZone

import org.virtuslab.jdbc.internal.TimeZones

import scala.util.boundary
import scala.util.boundary.break

/** Misc utils for handling time and date values.
  */
class TimestampUtils(
    /** True if the backend uses doubles for time values. False if long is used.
      */
    private val usesDouble: Boolean,
    private val timeZoneProvider: Provider[TimeZone]
) {
  import TimestampUtils._

  private var prevDefaultZoneFieldValue: TimeZone | Null = null
  private var defaultTimeZoneCache: TimeZone | Null = null

  private val sbuf = new java.lang.StringBuilder()

  // This calendar is used when user provides calendar in setX(, Calendar) method.
  // It ensures calendar is Gregorian.
  private val calendarWithUserTz: Calendar = new GregorianCalendar()

  private var calCache: Calendar | Null = null
  private var calCacheZone: ZoneOffset | Null = null

  private val lock = new ResourceLock()

  private def getCalendar(offset: ZoneOffset): Calendar = {
    if (calCache != null && Objects.equals(offset, calCacheZone)) {
      calCache.asInstanceOf[Calendar]
    } else {
      // normally we would use:
      // calCache = new GregorianCalendar(TimeZone.getTimeZone(offset));
      // But this seems to cause issues for some crazy offsets as returned by server for BC dates!
      val tzid =
        if (offset.getTotalSeconds() == 0) "UTC" else "GMT".concat(offset.getId())
      // Scala Native: a fixed zone of our own, as users' SimpleTimeZone (scala-java-time's) has no getOffset(long)
      // for Calendar to call (org.virtuslab.jdbc.internal.TimeZones)
      val syntheticTZ: TimeZone = TimeZones.fixed(tzid, offset.getTotalSeconds() * 1000)
      val newCal = new GregorianCalendar(syntheticTZ)
      calCache = newCal
      calCacheZone = offset
      newCal
    }
  }

  private[jdbc] def parseDate(dateBytes: Array[Byte]): ParsedTimestamp = {
    val parsedTimestamp = new ParsedTimestamp()
    var length = dateBytes.length

    if (dateBytes(length - 2) == 'B' && dateBytes(length - 1) == 'C') {
      length = length - 3
      parsedTimestamp.era = GregorianCalendar.BC
    }
    var var1 = 0
    parsedTimestamp.year = 0
    while (dateBytes(var1) != 45) {
      parsedTimestamp.year = parsedTimestamp.year * 10 + (dateBytes(var1) - 48)
      var1 += 1
    }

    var1 += 1

    parsedTimestamp.month = 0
    while (dateBytes(var1) != 45) {
      parsedTimestamp.month = parsedTimestamp.month * 10 + (dateBytes(var1) - 48)
      var1 += 1
    }

    var1 += 1

    parsedTimestamp.day = 0
    while (var1 < length) {
      parsedTimestamp.day = parsedTimestamp.day * 10 + (dateBytes(var1) - 48)
      var1 += 1
    }

    parsedTimestamp
  }

  /** Parse a string and return a timestamp representing its value.
    *
    * @param cal
    *   calendar to be used to parse the input string
    * @param s
    *   The ISO formatted date string to parse.
    * @return
    *   null if s is null or a timestamp of the parsed string s.
    * @throws SQLException
    *   if there is a problem parsing s.
    */
  @throws[SQLException]
  def toTimestamp(cal: Calendar | Null, s: String | Null): SqlTimestamp | Null = {
    // TODO: replace all internal usages so they do not need to create intermediate strings
    if (s == null) {
      null
    } else {
      toTimestamp(cal, s.asInstanceOf[String].getBytes(StandardCharsets.UTF_8))
    }
  }

  /** Parse an array of bytes and return a timestamp representing its value.
    *
    * @param cal
    *   calendar to be used to parse the input bytes
    * @param bytes
    *   The ISO formatted date to parse.
    * @return
    *   null if bytes is null or a timestamp of the parsed bytes.
    * @throws SQLException
    *   if there is a problem parsing bytes.
    */
  @throws[SQLException]
  def toTimestamp(cal: Calendar | Null, bytes: Array[Byte] | Null): SqlTimestamp | Null = {
    val ignore = lock.obtain()
    try {
      if (bytes == null) {
        null
      } else {
        val b = bytes.asInstanceOf[Array[Byte]]
        // convert postgres's infinity values to internal infinity magic value
        if (b(0) == 'i' && Arrays.equals(b, INFINITY)) {
          new SqlTimestamp(PGStatement.DATE_POSITIVE_INFINITY)
        } else if (b(0) == '-' && Arrays.equals(b, NEGATIVE_INFINITY)) {
          new SqlTimestamp(PGStatement.DATE_NEGATIVE_INFINITY)
        } else {
          val ts = parseBackendTimestamp(b)
          val useCal = if (ts.hasOffset) getCalendar(ts.offset) else setupCalendar(cal)
          useCal.set(Calendar.ERA, ts.era)
          useCal.set(Calendar.YEAR, ts.year)
          useCal.set(Calendar.MONTH, ts.month - 1)
          useCal.set(Calendar.DAY_OF_MONTH, ts.day)
          useCal.set(Calendar.HOUR_OF_DAY, ts.hour)
          useCal.set(Calendar.MINUTE, ts.minute)
          useCal.set(Calendar.SECOND, ts.second)
          useCal.set(Calendar.MILLISECOND, 0)

          val result = new SqlTimestamp(useCal.getTimeInMillis())
          result.setNanos(ts.nanos)
          result
        }
      }
    } finally {
      ignore.close()
    }
  }

  /** Parse a string and return a LocalTime representing its value.
    *
    * @param s
    *   The ISO formatted time string to parse.
    * @return
    *   null if s is null or a LocalTime of the parsed string s.
    * @throws SQLException
    *   if there is a problem parsing s.
    */
  @throws[SQLException]
  def toLocalTime(s: String | Null): LocalTime | Null = {
    if (s == null) {
      null
    } else if ("24:00:00".equals(s)) {
      LocalTime.MAX
    } else {
      try {
        LocalTime.parse(s.asInstanceOf[String])
      } catch {
        case nfe: DateTimeParseException =>
          throw new PSQLException(
            GT.tr("Bad value for type timestamp/date/time: {0}", s),
            PSQLState.BAD_DATETIME_FORMAT,
            nfe
          )
      }
    }
  }

  /** Returns the offset time object matching the given bytes with Oid#TIMETZ or Oid#TIME.
    *
    * @param bytes
    *   The binary encoded TIMETZ/TIME value.
    * @return
    *   The parsed offset time object.
    * @throws PSQLException
    *   If binary format could not be parsed.
    */
  @throws[PSQLException]
  def toOffsetTimeBin(bytes: Array[Byte]): OffsetTime = {
    if (bytes.length != 12) {
      throw new PSQLException(
        GT.tr("Unsupported binary encoding of {0}.", "time"),
        PSQLState.BAD_DATETIME_FORMAT
      )
    }

    val micros: Long =
      if (usesDouble) {
        val seconds = ByteConverter.float8(bytes, 0)
        (seconds * 1000000d).toLong
      } else {
        ByteConverter.int8(bytes, 0)
      }

    // postgres offset is negative, so we have to flip sign:
    val timeOffset = ZoneOffset.ofTotalSeconds(-ByteConverter.int4(bytes, 8))

    OffsetTime.of(LocalTime.ofNanoOfDay(Math.multiplyExact(micros, 1000L)), timeOffset)
  }

  /** Parse a string and return a OffsetTime representing its value.
    *
    * @param s
    *   The ISO formatted time string to parse.
    * @return
    *   null if s is null or a OffsetTime of the parsed string s.
    * @throws SQLException
    *   if there is a problem parsing s.
    */
  @throws[SQLException]
  def toOffsetTime(s: String | Null): OffsetTime | Null = {
    if (s == null) {
      null
    } else {
      toOffsetTime(s.asInstanceOf[String].getBytes(StandardCharsets.UTF_8))
    }
  }

  /** Parse an array of bytes and return a OffsetTime representing its value.
    *
    * @param bytes
    *   The ISO time formatted array of bytes time to parse.
    * @return
    *   null if bytes are null or a OffsetTime of the parsed string .
    * @throws SQLException
    *   if there is a problem parsing bytes.
    */
  @throws[SQLException]
  def toOffsetTime(bytes: Array[Byte] | Null): OffsetTime | Null = boundary {
    if (bytes == null) {
      break(null)
    }
    val b = bytes.asInstanceOf[Array[Byte]]
    // Not sure how to do this. There is no 24:00:00 in java, the largest time is 23:59:59.999999999-18:00
    var i = 0
    var mismatch = false
    while (!mismatch && i < 8) {
      if (b(i) != MAX_OFFSET(i)) {
        // Java `break`. A nested boundary would capture the OffsetTime.MAX break below meant for
        // the method's boundary (an inner boundary infers Any), so a flag ends the loop instead.
        mismatch = true
      } else if (i == 7) {
        break[OffsetTime | Null](OffsetTime.MAX)
      }
      i += 1
    }

    val ts = parseBackendTimestamp(b)
    OffsetTime.of(ts.hour, ts.minute, ts.second, ts.nanos, ts.offset)
  }

  /** @param s
    *   The ISO formatted date string to parse.
    * @return
    *   null if s is null or a LocalDateTime of the parsed string s.
    * @throws SQLException
    *   if there is a problem parsing s.
    */
  @throws[SQLException]
  def toLocalDateTime(s: String | Null): LocalDateTime | Null = {
    if (s == null) {
      null
    } else {
      toLocalDateTime(s.asInstanceOf[String].getBytes(StandardCharsets.UTF_8))
    }
  }

  /** Parse an array of bytes and return a LocalDateTime representing its value.
    *
    * @param bytes
    *   The ISO formatted date array of bytes to parse.
    * @return
    *   null if s is null or a LocalDateTime of the parsed string s.
    * @throws SQLException
    *   if there is a problem parsing bytes.
    */
  @throws[SQLException]
  def toLocalDateTime(bytes: Array[Byte] | Null): LocalDateTime | Null = {
    if (bytes == null) {
      null
    } else {
      val b = bytes.asInstanceOf[Array[Byte]]
      if (b(0) == 'i' && Arrays.equals(INFINITY, b)) {
        LocalDateTime.MAX
      } else if (b(0) == '-' && Arrays.equals(NEGATIVE_INFINITY, b)) {
        LocalDateTime.MIN
      } else {
        val ts = parseBackendTimestamp(b)

        // intentionally ignore time zone
        // 2004-10-19 10:23:54+03:00 is 2004-10-19 10:23:54 locally
        val result =
          LocalDateTime.of(ts.year, ts.month, ts.day, ts.hour, ts.minute, ts.second, ts.nanos)
        if (ts.era == GregorianCalendar.BC) {
          result.`with`(ChronoField.ERA, IsoEra.BCE.getValue().toLong)
        } else {
          result
        }
      }
    }
  }

  /** Returns the offset date time object matching the given bytes with Oid#TIMETZ. Not used
    * internally anymore, function is here to retain compatibility with previous versions
    *
    * @param t
    *   the time value
    * @return
    *   the matching offset date time
    * @deprecated
    *   was used internally, and not used anymore
    */
  @deprecated("was used internally, and not used anymore", "")
  def toOffsetDateTime(t: SqlTime): OffsetDateTime = {
    // hardcode utc because the backend does not provide us the timezone
    // hardcode UNIX epoch, JDBC requires OffsetDateTime but doesn't describe what date should be used
    t.toLocalTime().atDate(LocalDate.of(1970, 1, 1)).atOffset(ZoneOffset.UTC)
  }

  /** Parse a string and return a OffsetDateTime representing its value.
    *
    * @param s
    *   The ISO formatted date string to parse.
    * @return
    *   null if s is null or a OffsetDateTime of the parsed string s.
    * @throws SQLException
    *   if there is a problem parsing s.
    */
  @throws[SQLException]
  def toOffsetDateTime(s: String | Null): OffsetDateTime | Null = {
    if (s == null) {
      null
    } else {
      toOffsetDateTime(s.asInstanceOf[String].getBytes(StandardCharsets.UTF_8))
    }
  }

  /** Parse an array of bytes and return a OffsetDateTime representing its value.
    *
    * @param bytes
    *   The ISO formatted date string to parse.
    * @return
    *   null if bytes is null or an OffsetDateTime of the parsed array of bytes.
    * @throws SQLException
    *   if there is a problem parsing bytes.
    */
  @throws[SQLException]
  def toOffsetDateTime(bytes: Array[Byte] | Null): OffsetDateTime | Null = {
    if (bytes == null) {
      null
    } else {
      val b = bytes.asInstanceOf[Array[Byte]]
      // convert postgres's infinity values to internal infinity magic value
      if (b(0) == 'i' && Arrays.equals(INFINITY, b)) {
        OffsetDateTime.MAX
      } else if (b(0) == '-' && Arrays.equals(NEGATIVE_INFINITY, b)) {
        OffsetDateTime.MIN
      } else {
        val ts = parseBackendTimestamp(b)
        val result =
          OffsetDateTime.of(
            ts.year,
            ts.month,
            ts.day,
            ts.hour,
            ts.minute,
            ts.second,
            ts.nanos,
            ts.offset
          )
        if (ts.era == GregorianCalendar.BC) {
          result.`with`(ChronoField.ERA, IsoEra.BCE.getValue().toLong)
        } else {
          result
        }
      }
    }
  }

  /** Returns the offset date time object matching the given bytes with Oid#TIMESTAMPTZ.
    *
    * @param bytes
    *   The binary encoded local date time value.
    * @return
    *   The parsed local date time object.
    * @throws PSQLException
    *   If binary format could not be parsed.
    */
  @throws[PSQLException]
  def toOffsetDateTimeBin(bytes: Array[Byte]): OffsetDateTime = {
    val parsedTimestamp = this.toProlepticParsedTimestampBin(bytes)
    if (parsedTimestamp.infinity == Infinity.POSITIVE) {
      OffsetDateTime.MAX
    } else if (parsedTimestamp.infinity == Infinity.NEGATIVE) {
      OffsetDateTime.MIN
    } else {
      // hardcode utc because the backend does not provide us the timezone
      // Postgres is always UTC
      val instant =
        Instant.ofEpochSecond(parsedTimestamp.millis / 1000L, parsedTimestamp.nanos.toLong)
      OffsetDateTime.ofInstant(instant, ZoneOffset.UTC)
    }
  }

  @throws[SQLException]
  def toTime(cal: Calendar | Null, s: String | Null): SqlTime | Null = {
    // TODO: replace all internal usages so they do not need to create intermediate strings
    if (s == null) {
      null
    } else {
      toTime(cal, s.asInstanceOf[String].getBytes(StandardCharsets.UTF_8))
    }
  }

  @throws[SQLException]
  def toTime(cal: Calendar | Null, bytes: Array[Byte] | Null): SqlTime | Null = {
    val ignore = lock.obtain()
    try {
      // 1) Parse backend string
      if (bytes == null) {
        null
      } else {
        val ts = parseBackendTimestamp(bytes.asInstanceOf[Array[Byte]])
        val useCal = if (ts.hasOffset) getCalendar(ts.offset) else setupCalendar(cal)
        if (!ts.hasOffset) {
          // When no time zone provided (e.g. time or timestamp)
          // We get the year-month-day from the string, then truncate the day to 1970-01-01
          // This is used for timestamp -> time conversion
          // Note: this cannot be merged with "else" branch since
          // timestamps at which the time flips to/from DST depend on the date
          // For instance, 2000-03-26 02:00:00 is invalid timestamp in Europe/Moscow time zone
          // and the valid one is 2000-03-26 03:00:00. That is why we parse full timestamp
          // then set year to 1970 later
          useCal.set(Calendar.ERA, ts.era)
          useCal.set(Calendar.YEAR, ts.year)
          useCal.set(Calendar.MONTH, ts.month - 1)
          useCal.set(Calendar.DAY_OF_MONTH, ts.day)
        } else {
          // When time zone is given, we just pick the time part and assume date to be 1970-01-01
          // this is used for time, timez, and timestamptz parsing
          useCal.set(Calendar.ERA, GregorianCalendar.AD)
          useCal.set(Calendar.YEAR, 1970)
          useCal.set(Calendar.MONTH, Calendar.JANUARY)
          useCal.set(Calendar.DAY_OF_MONTH, 1)
        }
        useCal.set(Calendar.HOUR_OF_DAY, ts.hour)
        useCal.set(Calendar.MINUTE, ts.minute)
        useCal.set(Calendar.SECOND, ts.second)
        useCal.set(Calendar.MILLISECOND, 0)

        val timeMillis = useCal.getTimeInMillis() + ts.nanos / 1000000
        if (ts.hasOffset || (ts.year == 1970 && ts.era == GregorianCalendar.AD)) {
          // time with time zone has proper time zone, so the value can be returned as is
          new SqlTime(timeMillis)
        } else {
          // 2) Truncate date part so in given time zone the date would be formatted as 01/01/1970
          convertToTime(timeMillis, useCal.getTimeZone())
        }
      }
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  def toDate(cal: Calendar | Null, s: String | Null): SqlDate | Null = {
    // TODO: replace all internal usages so they do not need to create intermediate strings
    if (s == null) {
      null
    } else {
      toDate(cal, s.asInstanceOf[String].getBytes(StandardCharsets.UTF_8))
    }
  }

  @throws[SQLException]
  def toDate(cal0: Calendar | Null, dateBytes: Array[Byte] | Null): SqlDate | Null = {
    var cal = cal0
    val ignore = lock.obtain()
    try {
      if (dateBytes == null) {
        null
      } else {
        val b = dateBytes.asInstanceOf[Array[Byte]]
        if (b(0) == 'i' && Arrays.equals(INFINITY, b)) {
          new SqlDate(PGStatement.DATE_POSITIVE_INFINITY)
        } else if (b(0) == '-' && Arrays.equals(NEGATIVE_INFINITY, b)) {
          new SqlDate(PGStatement.DATE_NEGATIVE_INFINITY)
        } else {
          if (cal == null) {
            cal = Calendar.getInstance()
          }
          val c = cal.asInstanceOf[Calendar]

          var pt: ParsedTimestamp = null
          if (b.length > 13) {
            // this is a timestamp
            pt = parseBackendTimestamp(b)

            val useCal = if (pt.hasOffset) getCalendar(pt.offset) else setupCalendar(c)
            useCal.set(Calendar.ERA, pt.era)
            useCal.set(Calendar.YEAR, pt.year)
            useCal.set(Calendar.MONTH, pt.month - 1)
            useCal.set(Calendar.DAY_OF_MONTH, pt.day)
            useCal.set(Calendar.HOUR_OF_DAY, pt.hour)
            useCal.set(Calendar.MINUTE, pt.minute)
            useCal.set(Calendar.SECOND, pt.second)
            useCal.set(Calendar.MILLISECOND, 0)

            convertToDate(useCal.getTimeInMillis(), if (cal == null) null else c.getTimeZone())
          } else {
            pt = parseDate(b)
            // dates without time don't require timezone adjustment
            c.clear()

            c.set(Calendar.YEAR, pt.year)
            c.set(Calendar.DAY_OF_MONTH, pt.day)
            c.set(Calendar.MONTH, pt.month - 1)
            c.set(Calendar.ERA, pt.era)

            new SqlDate(c.getTimeInMillis())
          }
        }
      }
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  def toLocalDate(dateBytes: Array[Byte] | Null): LocalDate | Null = {
    val ignore = lock.obtain()
    try {
      if (dateBytes == null) {
        null
      } else {
        val b = dateBytes.asInstanceOf[Array[Byte]]
        if (b(0) == 'i' && Arrays.equals(INFINITY, b)) {
          LocalDateTime.MAX.toLocalDate()
        } else if (b(0) == '-' && Arrays.equals(NEGATIVE_INFINITY, b)) {
          LocalDateTime.MIN.toLocalDate()
        } else {
          val pt = parseDate(b)
          val ldt =
            LocalDateTime.of(pt.year, pt.month, pt.day, pt.hour, pt.minute, pt.second, pt.nanos)
          if (pt.era == GregorianCalendar.BC) {
            ldt.toLocalDate().`with`(ChronoField.ERA, IsoEra.BCE.getValue().toLong)
          } else {
            ldt.toLocalDate()
          }
        }
      }
    } finally {
      ignore.close()
    }
  }

  private def setupCalendar(cal: Calendar | Null): Calendar = {
    val timeZone: TimeZone | Null = if (cal == null) null else cal.asInstanceOf[Calendar].getTimeZone()
    getSharedCalendar(timeZone)
  }

  /** Get a shared calendar, applying the supplied time zone or the default time zone if null.
    *
    * @param timeZone
    *   time zone to be set for the calendar
    * @return
    *   The shared calendar.
    */
  def getSharedCalendar(timeZone0: TimeZone | Null): Calendar = {
    var timeZone = timeZone0
    if (timeZone == null) {
      timeZone = getDefaultTz()
    }
    val tmp = calendarWithUserTz
    tmp.setTimeZone(timeZone.asInstanceOf[TimeZone])
    tmp
  }

  def toString(cal: Calendar | Null, x: SqlTimestamp): String =
    toString(cal, x, true)

  def toString(cal0: Calendar | Null, x: SqlTimestamp, withTimeZone: Boolean): String = {
    val ignore = lock.obtain()
    try {
      if (x.getTime() == PGStatement.DATE_POSITIVE_INFINITY) {
        "infinity"
      } else if (x.getTime() == PGStatement.DATE_NEGATIVE_INFINITY) {
        "-infinity"
      } else {
        val cal = setupCalendar(cal0)
        var timeMillis = x.getTime()

        // Round to microseconds
        var nanos = x.getNanos()
        if (nanos >= MAX_NANOS_BEFORE_WRAP_ON_ROUND) {
          nanos = 0
          timeMillis += 1
        } else if (nanosExceed499(nanos)) {
          // PostgreSQL does not support nanosecond resolution yet, and appendTime will just ignore
          // 0..999 part of the nanoseconds, however we subtract nanos % 1000 to make the value
          // a little bit saner for debugging reasons
          nanos += 1000 - nanos % 1000
        }
        cal.setTimeInMillis(timeMillis)

        sbuf.setLength(0)

        appendDate(sbuf, cal)
        sbuf.append(' ')
        appendTime(sbuf, cal, nanos)
        if (withTimeZone) {
          appendTimeZone(sbuf, cal)
        }
        appendEra(sbuf, cal)

        sbuf.toString()
      }
    } finally {
      ignore.close()
    }
  }

  def toString(cal: Calendar | Null, x: SqlDate): String =
    toString(cal, x, true)

  def toString(cal0: Calendar | Null, x: SqlDate, withTimeZone: Boolean): String = {
    val ignore = lock.obtain()
    try {
      if (x.getTime() == PGStatement.DATE_POSITIVE_INFINITY) {
        "infinity"
      } else if (x.getTime() == PGStatement.DATE_NEGATIVE_INFINITY) {
        "-infinity"
      } else {
        val cal = setupCalendar(cal0)
        cal.setTime(x)

        sbuf.setLength(0)

        appendDate(sbuf, cal)
        appendEra(sbuf, cal)
        if (withTimeZone) {
          sbuf.append(' ')
          appendTimeZone(sbuf, cal)
        }

        sbuf.toString()
      }
    } finally {
      ignore.close()
    }
  }

  def toString(cal: Calendar | Null, x: SqlTime): String =
    toString(cal, x, true)

  def toString(cal0: Calendar | Null, x: SqlTime, withTimeZone: Boolean): String = {
    val ignore = lock.obtain()
    try {
      val cal = setupCalendar(cal0)
      cal.setTime(x)

      sbuf.setLength(0)

      appendTime(sbuf, cal, cal.get(Calendar.MILLISECOND) * 1000000)

      // The 'time' parser for <= 7.3 doesn't like timezones.
      if (withTimeZone) {
        appendTimeZone(sbuf, cal)
      }

      sbuf.toString()
    } finally {
      ignore.close()
    }
  }

  def toString(localDate: LocalDate): String = {
    val ignore = lock.obtain()
    try {
      if (LocalDate.MAX.equals(localDate)) {
        "infinity"
      } else if (localDate.isBefore(MIN_LOCAL_DATE)) {
        "-infinity"
      } else {
        sbuf.setLength(0)

        appendDate(sbuf, localDate)
        appendEra(sbuf, localDate)

        sbuf.toString()
      }
    } finally {
      ignore.close()
    }
  }

  def toString(localTime0: LocalTime): String = {
    var localTime = localTime0
    val ignore = lock.obtain()
    try {
      sbuf.setLength(0)

      if (localTime.isAfter(MAX_TIME)) {
        "24:00:00"
      } else {
        val nano = localTime.getNano()
        if (nanosExceed499(nano)) {
          // Technically speaking this is not a proper rounding, however
          // it relies on the fact that appendTime just truncates 000..999 nanosecond part
          localTime = localTime.plus(ONE_MICROSECOND)
        }
        appendTime(sbuf, localTime)

        sbuf.toString()
      }
    } finally {
      ignore.close()
    }
  }

  def toString(offsetTime0: OffsetTime): String = {
    var offsetTime = offsetTime0
    val ignore = lock.obtain()
    try {
      sbuf.setLength(0)

      val localTime = offsetTime.toLocalTime()
      if (localTime.isAfter(MAX_TIME)) {
        sbuf.append("24:00:00")
        appendTimeZone(sbuf, offsetTime.getOffset())
        sbuf.toString()
      } else {
        val nano = offsetTime.getNano()
        if (nanosExceed499(nano)) {
          // Technically speaking this is not a proper rounding, however
          // it relies on the fact that appendTime just truncates 000..999 nanosecond part
          offsetTime = offsetTime.plus(ONE_MICROSECOND)
        }
        appendTime(sbuf, localTime)
        appendTimeZone(sbuf, offsetTime.getOffset())

        sbuf.toString()
      }
    } finally {
      ignore.close()
    }
  }

  /** Converts `timetz` to string taking client time zone ([[timeZoneProvider]]) into account.
    * @param value
    *   binary representation of `timetz`
    * @return
    *   string representation of `timetz`
    */
  @throws[PSQLException]
  def toStringOffsetTimeBin(value: Array[Byte]): String = {
    val offsetTimeBin = toOffsetTimeBin(value)
    toString(withClientOffsetSameInstant(offsetTimeBin))
  }

  /** PostgreSQL does not store the time zone in the binary representation of timetz. However, we
    * want to preserve the output of `getString()` in both binary and text formats So we try a client
    * time zone when serializing [[OffsetTime]] to string.
    * @param input
    *   input offset time
    * @return
    *   adjusted offset time (it represents the same instant as the input one)
    */
  def withClientOffsetSameInstant(input: OffsetTime): OffsetTime = {
    if (input.equals(OffsetTime.MAX) || input.equals(OffsetTime.MIN)) {
      input
    } else {
      val timeZone = timeZoneProvider.get()
      val offsetMillis = timeZone.getRawOffset()
      input.withOffsetSameInstant(
        if (offsetMillis == 0) ZoneOffset.UTC
        else ZoneOffset.ofTotalSeconds(offsetMillis / 1000)
      )
    }
  }

  def toString(offsetDateTime0: OffsetDateTime): String = {
    var offsetDateTime = offsetDateTime0
    val ignore = lock.obtain()
    try {
      if (offsetDateTime.isAfter(MAX_OFFSET_DATETIME)) {
        "infinity"
      } else if (offsetDateTime.isBefore(MIN_OFFSET_DATETIME)) {
        "-infinity"
      } else {
        sbuf.setLength(0)

        val nano = offsetDateTime.getNano()
        if (nanosExceed499(nano)) {
          // Technically speaking this is not a proper rounding, however
          // it relies on the fact that appendTime just truncates 000..999 nanosecond part
          offsetDateTime = offsetDateTime.plus(ONE_MICROSECOND)
        }
        val localDateTime = offsetDateTime.toLocalDateTime()
        val localDate = localDateTime.toLocalDate()
        appendDate(sbuf, localDate)
        sbuf.append(' ')
        appendTime(sbuf, localDateTime.toLocalTime())
        appendTimeZone(sbuf, offsetDateTime.getOffset())
        appendEra(sbuf, localDate)

        sbuf.toString()
      }
    } finally {
      ignore.close()
    }
  }

  /** Converts `timestamptz` to string taking client time zone ([[timeZoneProvider]]) into account.
    * @param value
    *   binary representation of `timestamptz`
    * @return
    *   string representation of `timestamptz`
    */
  @throws[PSQLException]
  def toStringOffsetDateTime(value: Array[Byte]): String = {
    val offsetDateTime = toOffsetDateTimeBin(value)
    toString(withClientOffsetSameInstant(offsetDateTime))
  }

  /** PostgreSQL does not store the time zone in the binary representation of timestamptz. However,
    * we want to preserve the output of `getString()` in both binary and text formats So we try a
    * client time zone when serializing [[OffsetDateTime]] to string.
    * @param input
    *   input offset date time
    * @return
    *   adjusted offset date time (it represents the same instant as the input one)
    */
  def withClientOffsetSameInstant(input: OffsetDateTime): OffsetDateTime = {
    if (input.equals(OffsetDateTime.MAX) || input.equals(OffsetDateTime.MIN)) {
      input
    } else {
      var offsetMillis = 0
      val timeZone = timeZoneProvider.get()
      if (isSimpleTimeZone(timeZone.getID())) {
        offsetMillis = timeZone.getRawOffset()
      } else {
        // Scala Native: through TimeZones, as scala-java-time's TimeZone has no getOffset(long)
        offsetMillis = TimeZones.of(timeZone).getOffset(input.toEpochSecond() * 1000L)
      }
      input.withOffsetSameInstant(
        if (offsetMillis == 0) ZoneOffset.UTC
        else ZoneOffset.ofTotalSeconds(offsetMillis / 1000)
      )
    }
  }

  /** Formats [[LocalDateTime]] to be sent to the backend, thus it adds time zone. Do not use this
    * method in [[java.sql.ResultSet#getString(int)]]
    * @param localDateTime
    *   The local date to format as a String
    * @return
    *   The formatted local date
    */
  def toString(localDateTime0: LocalDateTime): String = {
    var localDateTime = localDateTime0
    val ignore = lock.obtain()
    try {
      if (localDateTime.isAfter(MAX_LOCAL_DATETIME)) {
        "infinity"
      } else if (localDateTime.isBefore(MIN_LOCAL_DATETIME)) {
        "-infinity"
      } else {
        sbuf.setLength(0)

        val nano = localDateTime.getNano()
        if (nanosExceed499(nano)) {
          localDateTime = localDateTime.plus(ONE_MICROSECOND)
        }

        val localDate = localDateTime.toLocalDate()
        appendDate(sbuf, localDate)
        sbuf.append(' ')
        appendTime(sbuf, localDateTime.toLocalTime())
        appendEra(sbuf, localDate)

        sbuf.toString()
      }
    } finally {
      ignore.close()
    }
  }

  /** Returns the SQL Date object matching the given bytes with [[org.postgresql.core.Oid.DATE]].
    *
    * @param tz
    *   The timezone used.
    * @param bytes
    *   The binary encoded date value.
    * @return
    *   The parsed date object.
    * @throws PSQLException
    *   If binary format could not be parsed.
    */
  @throws[PSQLException]
  def toDateBin(tz0: TimeZone | Null, bytes: Array[Byte]): SqlDate = {
    var tz = tz0
    if (bytes.length != 4) {
      throw new PSQLException(
        GT.tr("Unsupported binary encoding of {0}.", "date"),
        PSQLState.BAD_DATETIME_FORMAT
      )
    }
    val days = ByteConverter.int4(bytes, 0)
    if (tz == null) {
      tz = getDefaultTz()
    }
    val secs = toJavaSecs(days * 86400L)
    var millis = secs * 1000L

    if (millis <= PGStatement.DATE_NEGATIVE_SMALLER_INFINITY) {
      millis = PGStatement.DATE_NEGATIVE_INFINITY
    } else if (millis >= PGStatement.DATE_POSITIVE_SMALLER_INFINITY) {
      millis = PGStatement.DATE_POSITIVE_INFINITY
    } else {
      // Here be dragons: backend did not provide us the timezone, so we guess the actual point in
      // time

      millis = guessTimestamp(millis, tz)
    }
    new SqlDate(millis)
  }

  private def getDefaultTz(): TimeZone = boundary {
    // Fast path to getting the default timezone.
    if (DEFAULT_TIME_ZONE_FIELD != null) {
      // (the cached value is returned outside the try: boundary.Break is an Exception and the
      // catch below would swallow it)
      var cached = false
      try {
        val defaultTimeZone = DEFAULT_TIME_ZONE_FIELD.asInstanceOf[DefaultTimeZoneField].get()
        if (defaultTimeZone eq prevDefaultZoneFieldValue) {
          cached = true
        } else {
          prevDefaultZoneFieldValue = defaultTimeZone
        }
      } catch {
        case e: Exception =>
        // If this were to fail, fallback on slow method.
      }
      if (cached) {
        break(castNonNull(defaultTimeZoneCache).asInstanceOf[TimeZone])
      }
    }
    val tz = TimeZone.getDefault()
    defaultTimeZoneCache = tz
    tz
  }

  def hasFastDefaultTimeZone(): Boolean =
    DEFAULT_TIME_ZONE_FIELD != null

  /** Returns the SQL Time object matching the given bytes with [[org.postgresql.core.Oid.TIME]] or
    * [[org.postgresql.core.Oid.TIMETZ]].
    *
    * @param tz
    *   The timezone used when received data is [[org.postgresql.core.Oid.TIME]], ignored if data
    *   already contains [[org.postgresql.core.Oid.TIMETZ]].
    * @param bytes
    *   The binary encoded time value.
    * @return
    *   The parsed time object.
    * @throws PSQLException
    *   If binary format could not be parsed.
    */
  @throws[PSQLException]
  def toTimeBin(tz0: TimeZone | Null, bytes: Array[Byte]): SqlTime = {
    var tz = tz0
    if (bytes.length != 8 && bytes.length != 12) {
      throw new PSQLException(
        GT.tr("Unsupported binary encoding of {0}.", "time"),
        PSQLState.BAD_DATETIME_FORMAT
      )
    }

    var millis = 0L
    var timeOffset = 0

    if (usesDouble) {
      val time = ByteConverter.float8(bytes, 0)

      millis = (time * 1000).toLong
    } else {
      val time = ByteConverter.int8(bytes, 0)

      millis = time / 1000
    }

    if (bytes.length == 12) {
      timeOffset = ByteConverter.int4(bytes, 8)
      timeOffset *= -1000
      millis -= timeOffset
      new SqlTime(millis)
    } else {
      if (tz == null) {
        tz = getDefaultTz()
      }

      // Here be dragons: backend did not provide us the timezone, so we guess the actual point in
      // time
      millis = guessTimestamp(millis, tz)

      convertToTime(millis, tz.asInstanceOf[TimeZone]) // Ensure date part is 1970-01-01
    }
  }

  /** Returns the SQL Time object matching the given bytes with [[org.postgresql.core.Oid.TIME]].
    *
    * @param bytes
    *   The binary encoded time value.
    * @return
    *   The parsed time object.
    * @throws PSQLException
    *   If binary format could not be parsed.
    */
  @throws[PSQLException]
  def toLocalTimeBin(bytes: Array[Byte]): LocalTime = {
    if (bytes.length != 8) {
      throw new PSQLException(
        GT.tr("Unsupported binary encoding of {0}.", "time"),
        PSQLState.BAD_DATETIME_FORMAT
      )
    }

    var micros = 0L

    if (usesDouble) {
      val seconds = ByteConverter.float8(bytes, 0)

      micros = (seconds * 1000000d).toLong
    } else {
      micros = ByteConverter.int8(bytes, 0)
    }

    val nanos = Math.multiplyExact(micros, 1000L)

    if (nanos > MAX_TIME_NANOS) {
      LocalTime.MAX
    } else {
      LocalTime.ofNanoOfDay(nanos)
    }
  }

  /** Returns the SQL Timestamp object matching the given bytes with
    * [[org.postgresql.core.Oid.TIMESTAMP]] or [[org.postgresql.core.Oid.TIMESTAMPTZ]].
    *
    * @param tz
    *   The timezone used when received data is [[org.postgresql.core.Oid.TIMESTAMP]], ignored if
    *   data already contains [[org.postgresql.core.Oid.TIMESTAMPTZ]].
    * @param bytes
    *   The binary encoded timestamp value.
    * @param timestamptz
    *   True if the binary is in GMT.
    * @return
    *   The parsed timestamp object.
    * @throws PSQLException
    *   If binary format could not be parsed.
    */
  @throws[PSQLException]
  def toTimestampBin(tz: TimeZone | Null, bytes: Array[Byte], timestamptz: Boolean): SqlTimestamp = {
    val parsedTimestamp = this.toParsedTimestampBin(tz, bytes, timestamptz)
    if (parsedTimestamp.infinity == Infinity.POSITIVE) {
      new SqlTimestamp(PGStatement.DATE_POSITIVE_INFINITY)
    } else if (parsedTimestamp.infinity == Infinity.NEGATIVE) {
      new SqlTimestamp(PGStatement.DATE_NEGATIVE_INFINITY)
    } else {
      val ts = new SqlTimestamp(parsedTimestamp.millis)
      ts.setNanos(parsedTimestamp.nanos)
      ts
    }
  }

  @throws[PSQLException]
  private def toParsedTimestampBinPlain(bytes: Array[Byte]): ParsedBinaryTimestamp = boundary {
    if (bytes.length != 8) {
      throw new PSQLException(
        GT.tr("Unsupported binary encoding of {0}.", "timestamp"),
        PSQLState.BAD_DATETIME_FORMAT
      )
    }

    var secs = 0L
    var nanos = 0

    if (usesDouble) {
      val time = ByteConverter.float8(bytes, 0)
      if (time == Double.PositiveInfinity) {
        val ts = new ParsedBinaryTimestamp()
        ts.infinity = Infinity.POSITIVE
        break(ts)
      } else if (time == Double.NegativeInfinity) {
        val ts = new ParsedBinaryTimestamp()
        ts.infinity = Infinity.NEGATIVE
        break(ts)
      }

      secs = time.toLong
      nanos = ((time - secs) * 1000000).toInt
    } else {
      val time = ByteConverter.int8(bytes, 0)

      // compatibility with text based receiving, not strictly necessary
      // and can actually be confusing because there are timestamps
      // that are larger than infinite
      if (time == Long.MaxValue) {
        val ts = new ParsedBinaryTimestamp()
        ts.infinity = Infinity.POSITIVE
        break(ts)
      } else if (time == Long.MinValue) {
        val ts = new ParsedBinaryTimestamp()
        ts.infinity = Infinity.NEGATIVE
        break(ts)
      }

      secs = time / 1000000
      nanos = (time - secs * 1000000).toInt
    }
    if (nanos < 0) {
      secs -= 1
      nanos += 1000000
    }
    nanos *= 1000

    val millis = secs * 1000L

    val ts = new ParsedBinaryTimestamp()
    ts.millis = millis
    ts.nanos = nanos
    ts
  }

  @throws[PSQLException]
  private def toParsedTimestampBin(
      tz: TimeZone | Null,
      bytes: Array[Byte],
      timestamptz: Boolean
  ): ParsedBinaryTimestamp = {
    val ts = toParsedTimestampBinPlain(bytes)
    if (ts.infinity != null) {
      ts
    } else {
      var secs = ts.millis / 1000L

      secs = toJavaSecs(secs)
      var millis = secs * 1000L
      if (!timestamptz) {
        // Here be dragons: backend did not provide us the timezone, so we guess the actual point in
        // time
        millis = guessTimestamp(millis, tz)
      }

      ts.millis = millis
      ts
    }
  }

  @throws[PSQLException]
  private def toProlepticParsedTimestampBin(bytes: Array[Byte]): ParsedBinaryTimestamp = {
    val ts = toParsedTimestampBinPlain(bytes)
    if (ts.infinity != null) {
      ts
    } else {
      val secs = ts.millis / 1000L

      // postgres epoc to java epoc
      val millis = secs * 1000L + PG_EPOCH_DIFF.toMillis()

      ts.millis = millis
      ts
    }
  }

  /** Returns the local date time object matching the given bytes with
    * [[org.postgresql.core.Oid.TIMESTAMP]] or [[org.postgresql.core.Oid.TIMESTAMPTZ]].
    * @param bytes
    *   The binary encoded local date time value.
    *
    * @return
    *   The parsed local date time object.
    * @throws PSQLException
    *   If binary format could not be parsed.
    */
  @throws[PSQLException]
  def toLocalDateTimeBin(bytes: Array[Byte]): LocalDateTime = {
    val parsedTimestamp = this.toProlepticParsedTimestampBin(bytes)
    if (parsedTimestamp.infinity == Infinity.POSITIVE) {
      LocalDateTime.MAX
    } else if (parsedTimestamp.infinity == Infinity.NEGATIVE) {
      LocalDateTime.MIN
    } else {
      // hardcode utc because the backend does not provide us the timezone
      // Postgres is always UTC
      LocalDateTime.ofEpochSecond(
        parsedTimestamp.millis / 1000L,
        parsedTimestamp.nanos,
        ZoneOffset.UTC
      )
    }
  }

  /** Returns the local date time object matching the given bytes with
    * [[org.postgresql.core.Oid.DATE]] or [[org.postgresql.core.Oid.TIMESTAMP]].
    * @param bytes
    *   The binary encoded local date value.
    *
    * @return
    *   The parsed local date object.
    * @throws PSQLException
    *   If binary format could not be parsed.
    */
  @throws[PSQLException]
  def toLocalDateBin(bytes: Array[Byte]): LocalDate = {
    if (bytes.length != 4) {
      throw new PSQLException(
        GT.tr("Unsupported binary encoding of {0}.", "date"),
        PSQLState.BAD_DATETIME_FORMAT
      )
    }
    val days = ByteConverter.int4(bytes, 0)
    if (days == Integer.MAX_VALUE) {
      LocalDate.MAX
    } else if (days == Integer.MIN_VALUE) {
      LocalDate.MIN
    } else {
      // adapt from different Postgres Epoch and convert to LocalDate:
      LocalDate.ofEpochDay(PG_EPOCH_DIFF.toDays() + days)
    }
  }

  /** Given a UTC timestamp `millis` finds another point in time that is rendered in given time zone
    * `tz` exactly as "millis in UTC".
    *
    * <p>For instance, given 7 Jan 16:00 UTC and tz=GMT+02:00 it returns 7 Jan 14:00 UTC == 7 Jan
    * 16:00 GMT+02:00 Note that is not trivial for timestamps near DST change. For such cases, we
    * rely on [[Calendar]] to figure out the proper timestamp.</p>
    *
    * @param millis
    *   source timestamp
    * @param tz
    *   desired time zone
    * @return
    *   timestamp that would be rendered in `tz` like `millis` in UTC
    */
  private def guessTimestamp(millis: Long, tz0: TimeZone | Null): Long = {
    var tz = tz0
    if (tz == null) {
      // If client did not provide us with time zone, we use system default time zone
      tz = getDefaultTz()
    }
    val zone = tz.asInstanceOf[TimeZone]
    // The story here:
    // Backend provided us with something like '2015-10-04 13:40' and it did NOT provide us with a
    // time zone.
    // On top of that, user asked us to treat the timestamp as if it were in GMT+02:00.
    //
    // The code below creates such a timestamp that is rendered as '2015-10-04 13:40 GMT+02:00'
    // In other words, its UTC value should be 11:40 UTC == 13:40 GMT+02:00.
    // It is not sufficient to just subtract offset as you might cross DST change as you subtract.
    //
    // For instance, on 2000-03-26 02:00:00 Moscow went to DST, thus local time became 03:00:00
    // Suppose we deal with 2000-03-26 02:00:01
    // If you subtract offset from the timestamp, the time will be "a hour behind" since
    // "just a couple of hours ago the OFFSET was different"
    //
    // To make a long story short: we have UTC timestamp that looks like "2000-03-26 02:00:01" when
    // rendered in UTC tz.
    // We want to know another timestamp that will look like "2000-03-26 02:00:01" in Europe/Moscow
    // time zone.

    if (isSimpleTimeZone(zone.getID())) {
      // For well-known non-DST time zones, just subtract offset
      millis - zone.getRawOffset()
    } else {
      // For all the other time zones, enjoy debugging Calendar API
      // Here we do a straight-forward implementation that splits original timestamp into pieces and
      // composes it back.
      // Note: cal.setTimeZone alone is not sufficient as it would alter hour (it will try to keep the
      // same time instant value)
      val cal = calendarWithUserTz
      cal.setTimeZone(UTC_TIMEZONE)
      cal.setTimeInMillis(millis)
      val era = cal.get(Calendar.ERA)
      val year = cal.get(Calendar.YEAR)
      val month = cal.get(Calendar.MONTH)
      val day = cal.get(Calendar.DAY_OF_MONTH)
      val hour = cal.get(Calendar.HOUR_OF_DAY)
      val min = cal.get(Calendar.MINUTE)
      val sec = cal.get(Calendar.SECOND)
      val ms = cal.get(Calendar.MILLISECOND)
      cal.setTimeZone(zone)
      cal.set(Calendar.ERA, era)
      cal.set(Calendar.YEAR, year)
      cal.set(Calendar.MONTH, month)
      cal.set(Calendar.DAY_OF_MONTH, day)
      cal.set(Calendar.HOUR_OF_DAY, hour)
      cal.set(Calendar.MINUTE, min)
      cal.set(Calendar.SECOND, sec)
      cal.set(Calendar.MILLISECOND, ms)
      cal.getTimeInMillis()
    }
  }

  /** Extracts the date part from a timestamp.
    *
    * @param millis
    *   The timestamp from which to extract the date.
    * @param tz
    *   The time zone of the date.
    * @return
    *   The extracted date.
    */
  def convertToDate(millis0: Long, tz0: TimeZone | Null): SqlDate = {
    var millis = millis0
    var tz = tz0

    // no adjustments for the infinity hack values
    if (
      millis <= PGStatement.DATE_NEGATIVE_INFINITY
      || millis >= PGStatement.DATE_POSITIVE_INFINITY
    ) {
      new SqlDate(millis)
    } else {
      if (tz == null) {
        tz = getDefaultTz()
      }
      val zone = tz.asInstanceOf[TimeZone]
      if (isSimpleTimeZone(zone.getID())) {
        // Truncate to 00:00 of the day.
        // Suppose the input date is 7 Jan 15:40 GMT+02:00 (that is 13:40 UTC)
        // We want it to become 7 Jan 00:00 GMT+02:00
        // 1) Make sure millis becomes 15:40 in UTC, so add offset
        val offset = zone.getRawOffset()
        millis += offset
        // 2) Truncate hours, minutes, etc. Day is always 86400 seconds, no matter what leap seconds
        // are
        millis = floorDiv(millis, ONEDAY) * ONEDAY
        // 2) Now millis is 7 Jan 00:00 UTC, however we need that in GMT+02:00, so subtract some
        // offset
        millis -= offset
        // Now we have brand-new 7 Jan 00:00 GMT+02:00
        new SqlDate(millis)
      } else {
        val cal = calendarWithUserTz
        cal.setTimeZone(zone)
        cal.setTimeInMillis(millis)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)

        new SqlDate(cal.getTimeInMillis())
      }
    }
  }

  /** Extracts the time part from a timestamp. This method ensures the date part of output timestamp
    * looks like 1970-01-01 in given timezone.
    *
    * @param millis
    *   The timestamp from which to extract the time.
    * @param tz
    *   timezone to use.
    * @return
    *   The extracted time.
    */
  def convertToTime(millis0: Long, tz0: TimeZone): SqlTime = {
    var millis = millis0
    var tz = tz0
    if (tz == null) {
      tz = getDefaultTz()
    }
    if (isSimpleTimeZone(tz.getID())) {
      // Leave just time part of the day.
      // Suppose the input date is 2015 7 Jan 15:40 GMT+02:00 (that is 13:40 UTC)
      // We want it to become 1970 1 Jan 15:40 GMT+02:00
      // 1) Make sure millis becomes 15:40 in UTC, so add offset
      val offset = tz.getRawOffset()
      millis += offset
      // 2) Truncate year, month, day. Day is always 86400 seconds, no matter what leap seconds are
      millis = floorMod(millis, ONEDAY)
      // 2) Now millis is 1970 1 Jan 15:40 UTC, however we need that in GMT+02:00, so subtract some
      // offset
      millis -= offset
      // Now we have brand-new 1970 1 Jan 15:40 GMT+02:00
      new SqlTime(millis)
    } else {
      val cal = calendarWithUserTz
      cal.setTimeZone(tz)
      cal.setTimeInMillis(millis)
      cal.set(Calendar.ERA, GregorianCalendar.AD)
      cal.set(Calendar.YEAR, 1970)
      cal.set(Calendar.MONTH, 0)
      cal.set(Calendar.DAY_OF_MONTH, 1)

      new SqlTime(cal.getTimeInMillis())
    }
  }

  /** Returns the given time value as String matching what the current postgresql server would send
    * in text mode.
    *
    * @param time
    *   time value
    * @param withTimeZone
    *   whether timezone should be added
    * @return
    *   given time value as String
    */
  def timeToString(time: java.util.Date, withTimeZone: Boolean): String = {
    var cal: Calendar | Null = null
    if (withTimeZone) {
      cal = calendarWithUserTz
      calendarWithUserTz.setTimeZone(timeZoneProvider.get())
    }
    time match {
      case ts: SqlTimestamp => toString(cal, ts, withTimeZone)
      case t: SqlTime       => toString(cal, t, withTimeZone)
      case _                => toString(cal, time.asInstanceOf[SqlDate], withTimeZone)
    }
  }

  /** Converts the SQL Date to binary representation for [[org.postgresql.core.Oid.DATE]].
    *
    * @param tz
    *   The timezone used.
    * @param bytes
    *   The binary encoded date value.
    * @param value
    *   value
    * @throws PSQLException
    *   If binary format could not be parsed.
    */
  @throws[PSQLException]
  def toBinDate(tz0: TimeZone | Null, bytes: Array[Byte], value: SqlDate): Unit = {
    var tz = tz0
    var millis = value.getTime()

    if (tz == null) {
      tz = getDefaultTz()
    }
    // It "getOffset" is UNTESTED
    // See org.postgresql.jdbc.AbstractJdbc2Statement.setDate(int, java.sql.Date,
    // java.util.Calendar)
    // The problem is we typically do not know for sure what is the exact required date/timestamp
    // type
    // Thus pgjdbc sticks to text transfer.
    // Scala Native: through TimeZones, as scala-java-time's TimeZone has no getOffset(long)
    millis += TimeZones.of(tz.asInstanceOf[TimeZone]).getOffset(millis)

    val secs = toPgSecs(millis / 1000)
    ByteConverter.int4(bytes, 0, (secs / 86400).toInt)
  }
}

object TimestampUtils {

  /** Number of milliseconds in one day.
    */
  private val ONEDAY: Int = 24 * 3600 * 1000
  private val ZEROS: Array[Char] = Array('0', '0', '0', '0', '0', '0', '0', '0', '0')
  private val NUMBERS: Array[Array[Char]] = {
    // The expected maximum value is 60 (seconds), so 64 is used "just in case"
    val numbers = new Array[Array[Char]](64)
    var i = 0
    while (i < numbers.length) {
      numbers(i) = ((if (i < 10) "0" else "") + Integer.toString(i)).toCharArray()
      i += 1
    }
    numbers
  }
  private val GMT_ZONES: HashMap[String, TimeZone] = {
    val gmtZones = new HashMap[String, TimeZone]()
    // Backend's gmt-3 means GMT+03 in Java. Here a map is created so gmt-3 can be converted to
    // java TimeZone
    var i = -12
    while (i <= 14) {
      var timeZone: TimeZone = null
      var pgZoneName: String = null
      if (i == 0) {
        timeZone = TimeZones.getTimeZone("GMT")
        pgZoneName = "GMT"
      } else {
        // Scala Native: TimeZones.getTimeZone is the JDK's lookup (see org.virtuslab.jdbc.internal.TimeZones)
        timeZone = TimeZones.getTimeZone("GMT" + (if (i <= 0) "+" else "-") + Math.abs(i))
        pgZoneName = "GMT" + (if (i >= 0) "+" else "-")
      }

      if (i == 0) {
        gmtZones.put(pgZoneName, timeZone)
      } else {
        gmtZones.put(pgZoneName + Math.abs(i), timeZone)
        gmtZones.put(pgZoneName + new String(NUMBERS(Math.abs(i))), timeZone)
      }
      i += 1
    }
    gmtZones
  }
  private val MAX_NANOS_BEFORE_WRAP_ON_ROUND = 999999500
  private val ONE_MICROSECOND: Duration = Duration.ofNanos(1000)
  // LocalTime.MAX is 23:59:59.999_999_999, and it wraps to 24:00:00 when nanos exceed 999_999_499
  // since PostgreSQL has microsecond resolution only
  private val MAX_TIME: LocalTime = LocalTime.MAX.minus(Duration.ofNanos(500))
  private val MAX_TIME_NANOS: Long = MAX_TIME.toNanoOfDay()
  private val MAX_OFFSET_DATETIME: OffsetDateTime =
    OffsetDateTime.MAX.minus(Duration.ofMillis(500))
  private val MAX_LOCAL_DATETIME: LocalDateTime = LocalDateTime.MAX.minus(Duration.ofMillis(500))
  // low value for dates is   4713 BC
  private val MIN_LOCAL_DATE: LocalDate =
    LocalDate.of(4713, 1, 1).`with`(ChronoField.ERA, IsoEra.BCE.getValue().toLong)
  private val MIN_LOCAL_DATETIME: LocalDateTime = MIN_LOCAL_DATE.atStartOfDay()
  private val MIN_OFFSET_DATETIME: OffsetDateTime = MIN_LOCAL_DATETIME.atOffset(ZoneOffset.UTC)
  private val PG_EPOCH_DIFF: Duration =
    Duration.between(
      Instant.EPOCH,
      LocalDate.of(2000, 1, 1).atStartOfDay().toInstant(ZoneOffset.UTC)
    )

  /** Stand-in for `java.lang.reflect.Field` pointing at `TimeZone.defaultTimeZone`.
    */
  // Scala Native: java.lang.reflect.Field (getDeclaredField/setAccessible/get) is not available,
  // so the reflective handle is modelled as a reader of the private default time zone field.
  private trait DefaultTimeZoneField {
    def get(): TimeZone | Null
  }

  // Scala Native: there is no reflective access to the private `TimeZone.defaultTimeZone` field.
  // This behaves like `TimeZone.class.getDeclaredField("defaultTimeZone")` failing on a JDK without
  // that field: the exception is caught below and the fast path stays disabled.
  private def getDeclaredDefaultTimeZoneField(): DefaultTimeZoneField =
    throw new NoSuchFieldException("defaultTimeZone")

  private val DEFAULT_TIME_ZONE_FIELD: DefaultTimeZoneField | Null = {
    // Fast path to getting the default timezone.
    // Accessing the default timezone over and over creates a clone with regular API.
    // Because we don't mutate that object in our use of it, we can access the field directly.
    // This saves the creation of a clone everytime, and the memory associated to all these clones.
    var tzField: DefaultTimeZoneField | Null = null
    try {
      tzField = null
      // Avoid reflective access in Java 9+
      if (JavaVersion.getRuntimeVersion().compareTo(JavaVersion.v1_8) <= 0) {
        tzField = getDeclaredDefaultTimeZoneField()
        val defaultTz = TimeZone.getDefault()
        val tzFromField = tzField.asInstanceOf[DefaultTimeZoneField].get()
        if (defaultTz == null || !defaultTz.equals(tzFromField)) {
          tzField = null
        }
      }
    } catch {
      case e: Exception =>
        tzField = null
    }
    tzField
  }

  private val UTC_TIMEZONE: TimeZone = TimeZones.getTimeZone(ZoneOffset.UTC)

  private val INFINITY: Array[Byte] = "infinity".getBytes(StandardCharsets.UTF_8)
  private val NEGATIVE_INFINITY: Array[Byte] = "-infinity".getBytes(StandardCharsets.UTF_8)

  private val MAX_OFFSET: Array[Byte] = "24:00:00".getBytes(StandardCharsets.UTF_8)

  // Java: private static. Widened to private[jdbc] because the package-private parseDate returns
  // it; Scala rejects a private class escaping through a less private member's signature.
  private[jdbc] class ParsedTimestamp {
    var hasDate: Boolean = false
    var era: Int = GregorianCalendar.AD
    var year: Int = 1970
    var month: Int = 1

    var hasTime: Boolean = false
    var day: Int = 1
    var hour: Int = 0
    var minute: Int = 0
    var second: Int = 0
    var nanos: Int = 0

    var hasOffset: Boolean = false
    var offset: ZoneOffset = ZoneOffset.UTC
  }

  private class ParsedBinaryTimestamp {
    var infinity: Infinity | Null = null
    var millis: Long = 0L
    var nanos: Int = 0
  }

  private[jdbc] enum Infinity {
    case POSITIVE
    case NEGATIVE
  }

  /** Load date/time information into the provided calendar returning the fractional seconds.
    */
  @throws[SQLException]
  private def parseBackendTimestamp(s: Array[Byte]): ParsedTimestamp = {
    val slen = s.length

    // This is pretty gross..
    val result = new ParsedTimestamp()

    // We try to parse these fields in order; all are optional
    // (but some combinations don't make sense, e.g. if you have
    // both date and time then they must be whitespace-separated).
    // At least one of date and time must be present.

    // leading whitespace
    // yyyy-mm-dd
    // whitespace
    // hh:mm:ss
    // whitespace
    // timezone in one of the formats: +hh, -hh, +hh:mm, -hh:mm
    // whitespace
    // if date is present, an era specifier: AD or BC
    // trailing whitespace

    try {
      var start = skipWhitespace(s, 0) // Skip leading whitespace
      var end = firstNonDigit(s, start)
      var num = 0
      var sep: Byte = 0

      // Possibly read date.
      if (end < slen && s(end) == '-') {
        //
        // Date
        //
        result.hasDate = true

        // year
        result.year = number(s, start, end)
        start = end + 1 // Skip '-'

        // month
        end = firstNonDigit(s, start)
        result.month = number(s, start, end)

        if (end < slen) {
          sep = s(end)

          if (sep != '-') {
            throw new NumberFormatException(
              "Expected date to be dash-separated, got '" + sep + "'"
            )
          }
        }
        start = end + 1 // Skip '-'

        // day of month
        end = firstNonDigit(s, start)
        result.day = number(s, start, end)

        start = skipWhitespace(s, end) // Skip trailing whitespace
      }

      // Possibly read time.
      if (start < slen && Character.isDigit(s(start).toInt)) {
        //
        // Time.
        //

        result.hasTime = true

        // Hours

        end = firstNonDigit(s, start)
        result.hour = number(s, start, end)

        if (end < slen) {
          sep = s(end)
          if (sep != ':') {
            throw new NumberFormatException(
              "Expected time to be colon-separated, got '" + sep + "'"
            )
          }
        }
        start = end + 1 // Skip ':'

        // minutes

        end = firstNonDigit(s, start)
        result.minute = number(s, start, end)

        if (end < slen) {
          sep = s(end)
          if (sep != ':') {
            throw new NumberFormatException(
              "Expected time to be colon-separated, got '" + sep + "'"
            )
          }
        }

        start = end + 1 // Skip ':'

        // seconds

        end = firstNonDigit(s, start)
        result.second = number(s, start, end)
        start = end

        // Fractional seconds.
        if ((if (start < slen) s(start) else 0) == '.') {
          end = firstNonDigit(s, start + 1) // Skip '.'
          num = number(s, start + 1, end)

          var numlength = end - (start + 1)
          while (numlength < 9) {
            num *= 10
            numlength += 1
          }

          result.nanos = num
          start = end
        }

        start = skipWhitespace(s, start) // Skip trailing whitespace
      }

      // Possibly read timezone.
      sep = if (start < slen) s(start) else 0
      if (sep == '-' || sep == '+') {
        result.hasOffset = true

        val tzsign = if (sep == '-') -1 else 1
        var tzhr = 0
        var tzmin = 0
        var tzsec = 0

        end = firstNonDigit(s, start + 1) // Skip +/-
        tzhr = number(s, start + 1, end)
        start = end

        sep = if (start < slen) s(start) else 0
        if (sep == ':') {
          end = firstNonDigit(s, start + 1) // Skip ':'
          tzmin = number(s, start + 1, end)
          start = end
        } else {
          tzmin = 0
        }

        tzsec = 0
        sep = if (start < slen) s(start) else 0
        if (sep == ':') {
          end = firstNonDigit(s, start + 1) // Skip ':'
          tzsec = number(s, start + 1, end)
          start = end
        }

        result.offset =
          ZoneOffset.ofHoursMinutesSeconds(tzsign * tzhr, tzsign * tzmin, tzsign * tzsec)

        start = skipWhitespace(s, start) // Skip trailing whitespace
      }

      if (result.hasDate && start < slen) {
        if (slen - start >= 2) {
          if (s(start) == 'A' && s(start + 1) == 'D') {
            result.era = GregorianCalendar.AD
            start += 2
          } else if (s(start) == 'B' && s(start + 1) == 'C') {
            result.era = GregorianCalendar.BC
            start += 2
          }
        }
      }

      if (start < slen) {
        throw new NumberFormatException(
          "Trailing junk on timestamp: '" + new String(
            s,
            start,
            slen - start,
            StandardCharsets.UTF_8
          ) + "'"
        )
      }

      if (!result.hasTime && !result.hasDate) {
        throw new NumberFormatException("Timestamp has neither date nor time")
      }

    } catch {
      case nfe: NumberFormatException =>
        throw new PSQLException(
          GT.tr(
            "Bad value for type timestamp/date/time: {0}",
            new String(s, StandardCharsets.UTF_8)
          ),
          PSQLState.BAD_DATETIME_FORMAT,
          nfe
        )
    }

    result
  }

  /** Returns true when microsecond part of the time should be increased when rounding to
    * microseconds
    * @param nanos
    *   nanosecond part of the time
    * @return
    *   true when microsecond part of the time should be increased when rounding to microseconds
    */
  private def nanosExceed499(nanos: Int): Boolean =
    nanos % 1000 > 499

  private def appendDate(sb: java.lang.StringBuilder, cal: Calendar): Unit = {
    val year = cal.get(Calendar.YEAR)
    val month = cal.get(Calendar.MONTH) + 1
    val day = cal.get(Calendar.DAY_OF_MONTH)
    appendDate(sb, year, month, day)
  }

  private def appendDate(sb: java.lang.StringBuilder, year: Int, month: Int, day: Int): Unit = {
    // always use at least four digits for the year so very
    // early years, like 2, don't get misinterpreted
    //
    val prevLength = sb.length()
    sb.append(year)
    val leadingZerosForYear = 4 - (sb.length() - prevLength)
    if (leadingZerosForYear > 0) {
      sb.insert(prevLength, ZEROS, 0, leadingZerosForYear)
    }

    sb.append('-')
    sb.append(NUMBERS(month))
    sb.append('-')
    sb.append(NUMBERS(day))
  }

  private def appendTime(sb: java.lang.StringBuilder, cal: Calendar, nanos: Int): Unit = {
    val hours = cal.get(Calendar.HOUR_OF_DAY)
    val minutes = cal.get(Calendar.MINUTE)
    val seconds = cal.get(Calendar.SECOND)
    appendTime(sb, hours, minutes, seconds, nanos)
  }

  /** Appends time part to the `StringBuilder` in PostgreSQL-compatible format. The function
    * truncates `nanos` to microseconds. The value is expected to be rounded beforehand.
    * @param sb
    *   destination
    * @param hours
    *   hours
    * @param minutes
    *   minutes
    * @param seconds
    *   seconds
    * @param nanos
    *   nanoseconds
    */
  private def appendTime(
      sb: java.lang.StringBuilder,
      hours: Int,
      minutes: Int,
      seconds: Int,
      nanos: Int
  ): Unit = {
    sb.append(NUMBERS(hours))

    sb.append(':')
    sb.append(NUMBERS(minutes))

    sb.append(':')
    sb.append(NUMBERS(seconds))

    // Add nanoseconds.
    // This won't work for server versions < 7.2 which only want
    // a two digit fractional second, but we don't need to support 7.1
    // anymore and getting the version number here is difficult.
    //
    if (nanos >= 1000) {
      sb.append('.')
      val len = sb.length()
      sb.append(nanos / 1000) // append microseconds
      val needZeros = 6 - (sb.length() - len)
      if (needZeros > 0) {
        sb.insert(len, ZEROS, 0, needZeros)
      }

      var end = sb.length() - 1
      while (sb.charAt(end) == '0') {
        sb.deleteCharAt(end)
        end -= 1
      }
    }
  }

  private def appendTimeZone(sb: java.lang.StringBuilder, cal: Calendar): Unit = {
    val offset = (cal.get(Calendar.ZONE_OFFSET) + cal.get(Calendar.DST_OFFSET)) / 1000

    appendTimeZone(sb, offset)
  }

  private def appendTimeZone(sb: java.lang.StringBuilder, offset: Int): Unit = {
    val absoff = Math.abs(offset)
    val hours = absoff / 60 / 60
    val mins = (absoff - hours * 60 * 60) / 60
    val secs = absoff - hours * 60 * 60 - mins * 60

    sb.append(if (offset >= 0) "+" else "-")

    sb.append(NUMBERS(hours))

    if (!(mins == 0 && secs == 0)) {
      sb.append(':')

      sb.append(NUMBERS(mins))

      if (secs != 0) {
        sb.append(':')
        sb.append(NUMBERS(secs))
      }
    }
  }

  private def appendEra(sb: java.lang.StringBuilder, cal: Calendar): Unit = {
    if (cal.get(Calendar.ERA) == GregorianCalendar.BC) {
      sb.append(" BC")
    }
  }

  private def appendDate(sb: java.lang.StringBuilder, localDate: LocalDate): Unit = {
    val year = localDate.get(ChronoField.YEAR_OF_ERA)
    val month = localDate.getMonthValue()
    val day = localDate.getDayOfMonth()
    appendDate(sb, year, month, day)
  }

  private def appendTime(sb: java.lang.StringBuilder, localTime: LocalTime): Unit = {
    val hours = localTime.getHour()
    val minutes = localTime.getMinute()
    val seconds = localTime.getSecond()
    val nanos = localTime.getNano()
    appendTime(sb, hours, minutes, seconds, nanos)
  }

  private def appendTimeZone(sb: java.lang.StringBuilder, offset: ZoneOffset): Unit = {
    val offsetSeconds = offset.getTotalSeconds()

    appendTimeZone(sb, offsetSeconds)
  }

  private def appendEra(sb: java.lang.StringBuilder, localDate: LocalDate): Unit = {
    if (localDate.get(ChronoField.ERA) == IsoEra.BCE.getValue()) {
      sb.append(" BC")
    }
  }

  private def skipWhitespace(bytes: Array[Byte], start: Int): Int = boundary {
    val slen = bytes.length
    var i = start
    while (i < slen) {
      if (!Character.isWhitespace(bytes(i).toInt)) {
        break(i)
      }
      i += 1
    }
    slen
  }

  private def firstNonDigit(bytes: Array[Byte], start: Int): Int = boundary {
    val slen = bytes.length
    var i = start
    while (i < slen) {
      if (!Character.isDigit(bytes(i).toInt)) {
        break(i)
      }
      i += 1
    }
    slen
  }

  private def number(bytes: Array[Byte], start: Int, end: Int): Int = {
    if (start >= end) {
      throw new NumberFormatException()
    }
    var n = 0
    var i = start
    while (i < end) {
      n = 10 * n + (bytes(i) - '0')
      i += 1
    }
    n
  }

  private def isSimpleTimeZone(id: String): Boolean =
    id.startsWith("GMT") || id.startsWith("UTC")

  /** Converts the given postgresql seconds to java seconds. Reverse engineered by inserting varying
    * dates to postgresql and tuning the formula until the java dates matched. See [[toPgSecs]] for
    * the reverse operation.
    *
    * @param secs
    *   Postgresql seconds.
    * @return
    *   Java seconds.
    */
  private def toJavaSecs(secs0: Long): Long = {
    var secs = secs0
    // postgres epoc to java epoc
    secs += PG_EPOCH_DIFF.getSeconds()

    // Julian/Gregorian calendar cutoff point
    if (secs < -12219292800L) { // October 4, 1582 -> October 15, 1582
      secs += 86400 * 10
      if (secs < -14825808000L) { // 1500-02-28 -> 1500-03-01
        var extraLeaps = ((secs + 14825808000L) / 3155760000L).toInt
        extraLeaps -= 1
        extraLeaps -= extraLeaps / 4
        secs += extraLeaps * 86400L
      }
    }
    secs
  }

  /** Converts the given java seconds to postgresql seconds. See [[toJavaSecs]] for the reverse
    * operation. The conversion is valid for any year 100 BC onwards.
    *
    * @param secs
    *   Postgresql seconds.
    * @return
    *   Java seconds.
    */
  private def toPgSecs(secs0: Long): Long = {
    var secs = secs0
    // java epoc to postgres epoc
    secs -= PG_EPOCH_DIFF.getSeconds()

    // Julian/Gregorian calendar cutoff point
    if (secs < -13165977600L) { // October 15, 1582 -> October 4, 1582
      secs -= 86400 * 10
      if (secs < -15773356800L) { // 1500-03-01 -> 1500-02-28
        var years = ((secs + 15773356800L) / -3155823050L).toInt
        years += 1
        years -= years / 4
        secs += years * 86400L
      }
    }

    secs
  }

  /** Converts backend's TimeZone parameter to java format. Notable difference: backend's gmt-3 is
    * GMT+03 in Java.
    *
    * @param timeZone
    *   time zone to use
    * @return
    *   java TimeZone
    */
  def parseBackendTimeZone(timeZone: String): TimeZone = boundary {
    if (timeZone.startsWith("GMT")) {
      val tz = GMT_ZONES.get(timeZone)
      if (tz != null) {
        break(tz)
      }
    }
    // Scala Native: the JDK's lookup; scala-java-time's TimeZone.getTimeZone throws for IDs ZoneId.of rejects
    TimeZones.getTimeZone(timeZone)
  }

  private def floorDiv(x: Long, y: Long): Long = {
    var r = x / y
    // if the signs are different and modulo not zero, round down
    if ((x ^ y) < 0 && (r * y != x)) {
      r -= 1
    }
    r
  }

  private def floorMod(x: Long, y: Long): Long =
    x - floorDiv(x, y) * y
}
