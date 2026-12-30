/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util.logging

import java.io.{PrintWriter, StringWriter}
import java.time.{Instant, ZoneId, ZoneOffset, ZonedDateTime}
import java.time.temporal.{ChronoField, TemporalAccessor, TemporalQueries}
import java.util.{
  MissingFormatArgumentException,
  UnknownFormatConversionException
}

/** Scala Native port of `java.util.logging.SimpleFormatter`.
  *
  * Print a brief summary of the LogRecord in a human readable format. The
  * summary will typically be 1 or 2 lines.
  *
  * The format is taken from the `java.util.logging.SimpleFormatter.format`
  * system property, then from the LogManager property of the same name, and
  * otherwise is the JDK default
  * `%1$tb %1$td, %1$tY %1$tl:%1$tM:%1$tS %1$Tp %2$s%n%4$s: %5$s%6$s%n`. An
  * invalid format falls back to the default, as in the JDK.
  *
  * The format arguments are: 1 date (ZonedDateTime), 2 source, 3 logger, 4
  * level, 5 message, 6 thrown.
  */
class SimpleFormatter extends Formatter {

  private val simpleFormat: String = SimpleFormatter.getSimpleFormat()

  /** Format the given LogRecord. */
  override def format(record: LogRecord): String = {
    val zdt = ZonedDateTime.ofInstant(
      record.getInstant(),
      LogFormat.systemZone()
    )
    var source: String = null
    if (record.getSourceClassName() != null) {
      source = record.getSourceClassName()
      if (record.getSourceMethodName() != null) {
        source += " " + record.getSourceMethodName()
      }
    } else {
      source = record.getLoggerName()
    }
    val message = formatMessage(record)
    var throwable = ""
    if (record.getThrown() != null) {
      val sw = new StringWriter()
      val pw = new PrintWriter(sw)
      pw.println()
      record.getThrown().printStackTrace(pw)
      pw.close()
      throwable = sw.toString()
    }
    LogFormat.format(
      simpleFormat,
      scala.Array[AnyRef](
        zdt,
        source,
        record.getLoggerName(),
        record.getLevel().getLocalizedLevelName(),
        message,
        throwable
      )
    )
  }
}

object SimpleFormatter {
  private val FORMAT_PROP_KEY = "java.util.logging.SimpleFormatter.format"
  private[logging] val DEFAULT_FORMAT =
    "%1$tb %1$td, %1$tY %1$tl:%1$tM:%1$tS %1$Tp %2$s%n%4$s: %5$s%6$s%n"

  // JDK: jdk.internal.logger.SurrogateLogger.getSimpleFormat
  private def getSimpleFormat(): String = {
    var format = System.getProperty(FORMAT_PROP_KEY)
    if (format == null) {
      format = LogManager.getLogManager().getProperty(FORMAT_PROP_KEY)
    }
    if (format != null) {
      try {
        // validate the user-defined format string
        LogFormat.format(
          format,
          scala.Array[AnyRef](
            ZonedDateTime.now(LogFormat.systemZone()),
            "",
            "",
            "",
            "",
            ""
          )
        )
        format
      } catch {
        case _: IllegalArgumentException =>
          // illegal syntax; fall back to the default format
          DEFAULT_FORMAT
      }
    } else DEFAULT_FORMAT
  }
}

/** A `java.util.Formatter`-compatible format engine for the logging formats.
  *
  * Scala Native's `java.util.Formatter` has no date/time (`%t`/`%T`)
  * conversions, which the SimpleFormatter format relies on. This engine parses
  * format specifiers with the JDK grammar, renders date/time conversions itself
  * (English names, like the JDK under an English default locale), and
  * delegates every other conversion to `String.format`.
  */
private[logging] object LogFormat {

  // Here rather than in `object SimpleFormatter`: scaladoc resolves `SimpleFormatter` to the JDK's class,
  // which has no such member.
  private[logging] def systemZone(): ZoneId =
    try ZoneId.systemDefault()
    catch { case _: Exception => ZoneOffset.UTC }

  // %[argument_index$][flags][width][.precision][t]conversion
  private val fsPattern = java.util.regex.Pattern.compile(
    "%(\\d+\\$)?([-#+ 0,(\\<]*)?(\\d+)?(\\.\\d+)?([tT])?([a-zA-Z%])"
  )

  private val shortMonths = scala.Array(
    "Jan",
    "Feb",
    "Mar",
    "Apr",
    "May",
    "Jun",
    "Jul",
    "Aug",
    "Sep",
    "Oct",
    "Nov",
    "Dec"
  )
  private val longMonths = scala.Array(
    "January",
    "February",
    "March",
    "April",
    "May",
    "June",
    "July",
    "August",
    "September",
    "October",
    "November",
    "December"
  )
  // ISO day-of-week order: Monday = 1
  private val shortDays =
    scala.Array("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
  private val longDays = scala.Array(
    "Monday",
    "Tuesday",
    "Wednesday",
    "Thursday",
    "Friday",
    "Saturday",
    "Sunday"
  )

  def format(fmt: String, args: scala.Array[AnyRef]): String = {
    val sb = new java.lang.StringBuilder()
    val m = fsPattern.matcher(fmt)
    var i = 0
    var ordinary = -1
    var last = -1
    val len = fmt.length()
    while (i < len) {
      val pct = fmt.indexOf('%', i)
      if (pct < 0) {
        sb.append(fmt, i, len)
        i = len
      } else {
        sb.append(fmt, i, pct)
        if (!m.find(pct) || m.start() != pct) {
          val bad = if (pct + 1 < len) fmt.charAt(pct + 1).toString else "%"
          throw new UnknownFormatConversionException(bad)
        }
        val spec = m.group()
        val indexStr = m.group(1)
        val flags = if (m.group(2) == null) "" else m.group(2)
        val width = m.group(3)
        val precision = m.group(4)
        val dt = m.group(5)
        val conv = m.group(6).charAt(0)
        i = m.end()

        if (dt == null && (conv == 'n' || conv == '%')) {
          // no argument
          sb.append(String.format(spec))
        } else {
          val index =
            if (flags.indexOf('<') >= 0) {
              if (last < 0)
                throw new java.util.MissingFormatArgumentException(spec)
              last
            } else if (indexStr != null) {
              indexStr.substring(0, indexStr.length() - 1).toInt - 1
            } else {
              ordinary += 1
              ordinary
            }
          if (index < 0 || index >= args.length) {
            throw new MissingFormatArgumentException(spec)
          }
          last = index
          val arg = args(index)
          if (dt != null) {
            if (precision != null) {
              throw new java.util.IllegalFormatPrecisionException(
                precision.substring(1).toInt
              )
            }
            var s =
              if (arg == null) "null"
              else printTime(toTemporal(arg, conv), conv)
            if (dt == "T") s = s.toUpperCase(java.util.Locale.ROOT)
            if (width != null) {
              val w = width.toInt
              if (s.length() < w) {
                val pad = " " * (w - s.length())
                s = if (flags.indexOf('-') >= 0) s + pad else pad + s
              }
            } else if (flags.indexOf('-') >= 0) {
              throw new java.util.MissingFormatWidthException(spec)
            }
            sb.append(s)
          } else {
            val cleanFlags = flags.replace("<", "")
            val sub = "%" + cleanFlags +
              (if (width == null) "" else width) +
              (if (precision == null) "" else precision) + conv
            sb.append(String.format(sub, arg))
          }
        }
      }
    }
    sb.toString()
  }

  private def toTemporal(arg: AnyRef, conv: Char): TemporalAccessor =
    arg match {
      case t: TemporalAccessor => t
      case l: java.lang.Long =>
        ZonedDateTime.ofInstant(
          Instant.ofEpochMilli(l.longValue()),
          LogFormat.systemZone()
        )
      case d: java.util.Date =>
        ZonedDateTime.ofInstant(d.toInstant(), LogFormat.systemZone())
      case c: java.util.Calendar =>
        ZonedDateTime.ofInstant(
          Instant.ofEpochMilli(c.getTimeInMillis()),
          LogFormat.systemZone()
        )
      case _ =>
        throw new java.util.IllegalFormatConversionException(
          conv,
          arg.getClass()
        )
    }

  private def pad(sb: java.lang.StringBuilder, v: Long, width: Int): Unit = {
    val s = java.lang.Long.toString(v)
    var n = width - s.length()
    while (n > 0) {
      sb.append('0')
      n -= 1
    }
    sb.append(s)
  }

  private def printTime(t: TemporalAccessor, c: Char): String = {
    val sb = new java.lang.StringBuilder()
    print(sb, t, c)
    sb.toString()
  }

  // JDK java.util.Formatter.FormatSpecifier.print(StringBuilder,
  // TemporalAccessor, char, Locale)
  private def print(
      sb: java.lang.StringBuilder,
      t: TemporalAccessor,
      c: Char
  ): java.lang.StringBuilder = {
    c match {
      case 'H' => // 'H' (00 - 23)
        pad(sb, t.get(ChronoField.HOUR_OF_DAY).toLong, 2)
      case 'k' => // 'k' (0 - 23) -- like H
        sb.append(t.get(ChronoField.HOUR_OF_DAY))
      case 'I' => // 'I' (01 - 12)
        pad(sb, t.get(ChronoField.CLOCK_HOUR_OF_AMPM).toLong, 2)
      case 'l' => // 'l' (1 - 12) -- like I
        sb.append(t.get(ChronoField.CLOCK_HOUR_OF_AMPM))
      case 'M' => // 'M' (00 - 59)
        pad(sb, t.get(ChronoField.MINUTE_OF_HOUR).toLong, 2)
      case 'N' => // 'N' (000000000 - 999999999)
        pad(sb, t.get(ChronoField.NANO_OF_SECOND).toLong, 9)
      case 'L' => // 'L' (000 - 999)
        pad(sb, t.get(ChronoField.MILLI_OF_SECOND).toLong, 3)
      case 'Q' => // 'Q' (0 - 99...)
        val i = t.getLong(ChronoField.INSTANT_SECONDS) * 1000L +
          t.getLong(ChronoField.MILLI_OF_SECOND)
        sb.append(i)
      case 'p' => // 'p' (am or pm)
        // Calendar.AM = 0, Calendar.PM = 1, LocaleElements defines upper
        val ampm = scala.Array("AM", "PM")
        val s = ampm(t.get(ChronoField.AMPM_OF_DAY))
        sb.append(s.toLowerCase(java.util.Locale.ROOT))
      case 's' => // 's' (0 - 99...) -- Seconds since epoch
        sb.append(t.getLong(ChronoField.INSTANT_SECONDS))
      case 'S' => // 'S' (00 - 60 - leap second)
        pad(sb, t.get(ChronoField.SECOND_OF_MINUTE).toLong, 2)
      case 'z' => // 'z' ({-|+}####) - ls minus?
        var i = t.get(ChronoField.OFFSET_SECONDS)
        val neg = i < 0
        sb.append(if (neg) '-' else '+')
        if (neg) i = -i
        val min = i / 60
        // combine minute and hour into a single integer
        val offset = (min / 60) * 100 + (min % 60)
        pad(sb, offset.toLong, 4)
      case 'Z' => // 'Z' (symbol)
        val zid = t.query(TemporalQueries.zone())
        if (zid == null) {
          throw new java.util.IllegalFormatConversionException(
            c,
            t.getClass()
          )
        }
        zid match {
          case _: ZoneOffset => sb.append(zid.getId())
          case _ =>
            val name =
              try {
                zid.getDisplayName(
                  java.time.format.TextStyle.SHORT,
                  java.util.Locale.getDefault()
                )
              } catch { case _: Exception => zid.getId() }
            sb.append(name)
        }

      // Date
      case 'a' => // 'a' short day name
        sb.append(shortDays(t.get(ChronoField.DAY_OF_WEEK) - 1))
      case 'A' => // 'A' full day name
        sb.append(longDays(t.get(ChronoField.DAY_OF_WEEK) - 1))
      case 'b' | 'h' => // 'b'/'h' short month name
        sb.append(shortMonths(t.get(ChronoField.MONTH_OF_YEAR) - 1))
      case 'B' => // 'B' full month name
        sb.append(longMonths(t.get(ChronoField.MONTH_OF_YEAR) - 1))
      case 'C' => // 'C' (00 - 99)
        pad(sb, (t.get(ChronoField.YEAR_OF_ERA) / 100).toLong, 2)
      case 'd' => // 'd' (01 - 31)
        pad(sb, t.get(ChronoField.DAY_OF_MONTH).toLong, 2)
      case 'e' => // 'e' (1 - 31) -- like d
        sb.append(t.get(ChronoField.DAY_OF_MONTH))
      case 'j' => // 'j' (001 - 366)
        pad(sb, t.get(ChronoField.DAY_OF_YEAR).toLong, 3)
      case 'm' => // 'm' (01 - 12)
        pad(sb, t.get(ChronoField.MONTH_OF_YEAR).toLong, 2)
      case 'y' => // 'y' (00 - 99)
        pad(sb, (t.get(ChronoField.YEAR_OF_ERA) % 100).toLong, 2)
      case 'Y' => // 'Y' (0000 - 9999)
        pad(sb, t.get(ChronoField.YEAR_OF_ERA).toLong, 4)

      // Composites
      case 'R' | 'T' => // 'R' (hh:mm same as %H:%M), 'T' (hh:mm:ss)
        print(sb, t, 'H').append(':')
        print(sb, t, 'M')
        if (c == 'T') {
          sb.append(':')
          print(sb, t, 'S')
        }
      case 'r' => // 'r' (hh:mm:ss [AP]M)
        print(sb, t, 'I').append(':')
        print(sb, t, 'M').append(':')
        print(sb, t, 'S').append(' ')
        // this may be in wrong place for some locales
        val tsb = new java.lang.StringBuilder()
        print(tsb, t, 'p')
        sb.append(tsb.toString().toUpperCase(java.util.Locale.ROOT))
      case 'c' => // 'c' (Sat Feb 03 04:05:06 PST 1999)
        print(sb, t, 'a').append(' ')
        print(sb, t, 'b').append(' ')
        print(sb, t, 'd').append(' ')
        print(sb, t, 'T').append(' ')
        print(sb, t, 'Z').append(' ')
        print(sb, t, 'Y')
      case 'D' => // 'D' (mm/dd/yy)
        print(sb, t, 'm').append('/')
        print(sb, t, 'd').append('/')
        print(sb, t, 'y')
      case 'F' => // 'F' (%Y-%m-%d)
        print(sb, t, 'Y').append('-')
        print(sb, t, 'm').append('-')
        print(sb, t, 'd')
      case _ =>
        throw new UnknownFormatConversionException("t" + c)
    }
    sb
  }
}
