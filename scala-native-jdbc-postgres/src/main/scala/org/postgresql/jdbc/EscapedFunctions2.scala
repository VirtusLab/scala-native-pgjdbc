/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.util.GT
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

import java.sql.SQLException
import java.util.{List => JList, Locale}
import java.util.concurrent.{ConcurrentHashMap, ConcurrentMap}

/** This class stores supported escaped functions.
  *
  * Note: this is a pgjdbc-internal class, so it is not supposed to be used
  * outside of the driver.
  *
  * The original Java implementation looks up handlers reflectively via
  * [[java.lang.reflect.Method]]. Scala Native has no reflection, so we expose
  * an explicit functional handler type instead; the semantics match the Java
  * registry exactly (lookup key is the lowercased function name, with a hot
  * cache of the originally-cased name).
  */
object EscapedFunctions2 {

  /** Handler signature for a translated escaped function. */
  type FunctionHandler =
    (StringBuilder, JList[? <: CharSequence]) => Unit

  // constants for timestampadd and timestampdiff
  private final val SQL_TSI_ROOT = "SQL_TSI_"
  private final val SQL_TSI_DAY = "SQL_TSI_DAY"
  // SQL_TSI_FRAC_SECOND — intentionally unused
  private final val SQL_TSI_HOUR = "SQL_TSI_HOUR"
  private final val SQL_TSI_MINUTE = "SQL_TSI_MINUTE"
  private final val SQL_TSI_MONTH = "SQL_TSI_MONTH"
  private final val SQL_TSI_QUARTER = "SQL_TSI_QUARTER"
  private final val SQL_TSI_SECOND = "SQL_TSI_SECOND"
  private final val SQL_TSI_WEEK = "SQL_TSI_WEEK"
  private final val SQL_TSI_YEAR = "SQL_TSI_YEAR"

  /** Storage for function implementations. Keys are lowercase function names
    * (without the `sql` prefix that the Java reflection-based version strips
    * from its method names). Values are handler closures.
    */
  private val FUNCTION_MAP: ConcurrentMap[String, FunctionHandler] =
    createFunctionMap()

  private def createFunctionMap(): ConcurrentMap[String, FunctionHandler] = {
    val m = new ConcurrentHashMap[String, FunctionHandler]()
    m.put("ceiling", sqlceiling _)
    m.put("log", sqllog _)
    m.put("log10", sqllog10 _)
    m.put("power", sqlpower _)
    m.put("truncate", sqltruncate _)
    m.put("char", sqlchar _)
    m.put("concat", sqlconcat _)
    m.put("insert", sqlinsert _)
    m.put("lcase", sqllcase _)
    m.put("left", sqlleft _)
    m.put("length", sqllength _)
    m.put("locate", sqllocate _)
    m.put("ltrim", sqlltrim _)
    m.put("right", sqlright _)
    m.put("rtrim", sqlrtrim _)
    m.put("space", sqlspace _)
    m.put("substring", sqlsubstring _)
    m.put("ucase", sqlucase _)
    m.put("curdate", sqlcurdate _)
    m.put("curtime", sqlcurtime _)
    m.put("dayname", sqldayname _)
    m.put("dayofmonth", sqldayofmonth _)
    m.put("dayofweek", sqldayofweek _)
    m.put("dayofyear", sqldayofyear _)
    m.put("hour", sqlhour _)
    m.put("minute", sqlminute _)
    m.put("month", sqlmonth _)
    m.put("monthname", sqlmonthname _)
    m.put("quarter", sqlquarter _)
    m.put("second", sqlsecond _)
    m.put("week", sqlweek _)
    m.put("year", sqlyear _)
    m.put("timestampadd", sqltimestampadd _)
    m.put("timestampdiff", sqltimestampdiff _)
    m.put("database", sqldatabase _)
    m.put("ifnull", sqlifnull _)
    m.put("user", sqluser _)
    m
  }

  /** Get the handler implementing the given function.
    *
    * @param functionName
    *   name of the searched function
    * @return
    *   a handler, or null if not found
    */
  def getFunction(functionName: String): FunctionHandler | Null = {
    val direct = FUNCTION_MAP.get(functionName)
    if (direct != null) return direct
    // FIXME: this probably should not use the US locale
    val nameLower = functionName.toLowerCase(Locale.US)
    if (nameLower.equals(functionName)) {
      // Input name was in lower case, the function is not there
      return null
    }
    val method = FUNCTION_MAP.get(nameLower)
    if (method != null && FUNCTION_MAP.size() < 1000) {
      // Avoid OutOfMemoryError in case input function names are randomized
      // The number of methods is finite, however the number of upper-lower
      // case combinations is quite a few.
      FUNCTION_MAP.putIfAbsent(functionName, method)
    }
    method
  }

  // ** numeric functions translations **

  /** ceiling to ceil translation. */
  @throws[SQLException]
  def sqlceiling(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = singleArgumentFunctionCall(buf, "ceil(", "ceiling", parsedArgs)

  /** log to ln translation. */
  @throws[SQLException]
  def sqllog(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = singleArgumentFunctionCall(buf, "ln(", "log", parsedArgs)

  /** log10 to log translation. */
  @throws[SQLException]
  def sqllog10(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = singleArgumentFunctionCall(buf, "log(", "log10", parsedArgs)

  /** power to pow translation. */
  @throws[SQLException]
  def sqlpower(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = twoArgumentsFunctionCall(buf, "pow(", "power", parsedArgs)

  /** truncate to trunc translation. */
  @throws[SQLException]
  def sqltruncate(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = twoArgumentsFunctionCall(buf, "trunc(", "truncate", parsedArgs)

  // ** string functions translations **

  /** char to chr translation. */
  @throws[SQLException]
  def sqlchar(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = singleArgumentFunctionCall(buf, "chr(", "char", parsedArgs)

  /** concat translation. */
  def sqlconcat(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = appendCall(buf, "(", "||", ")", parsedArgs)

  /** insert to overlay translation. */
  @throws[SQLException]
  def sqlinsert(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = {
    if (parsedArgs.size() != 4) {
      throw new PSQLException(
        GT.tr("{0} function takes four and only four argument.", "insert"),
        PSQLState.SYNTAX_ERROR
      )
    }
    buf.append("overlay(")
    buf.append(parsedArgs.get(0)).append(" placing ").append(parsedArgs.get(3))
    buf
      .append(" from ")
      .append(parsedArgs.get(1))
      .append(" for ")
      .append(parsedArgs.get(2))
    buf.append(')')
  }

  /** lcase to lower translation. */
  @throws[SQLException]
  def sqllcase(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = singleArgumentFunctionCall(buf, "lower(", "lcase", parsedArgs)

  /** left to substring translation. */
  @throws[SQLException]
  def sqlleft(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = {
    if (parsedArgs.size() != 2) {
      throw new PSQLException(
        GT.tr("{0} function takes two and only two arguments.", "left"),
        PSQLState.SYNTAX_ERROR
      )
    }
    appendCall(buf, "substring(", " for ", ")", parsedArgs)
  }

  /** length translation. */
  @throws[SQLException]
  def sqllength(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = {
    if (parsedArgs.size() != 1) {
      throw new PSQLException(
        GT.tr("{0} function takes one and only one argument.", "length"),
        PSQLState.SYNTAX_ERROR
      )
    }
    appendCall(buf, "length(trim(trailing from ", "", "))", parsedArgs)
  }

  /** locate translation. */
  @throws[SQLException]
  def sqllocate(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = {
    if (parsedArgs.size() == 2) {
      appendCall(buf, "position(", " in ", ")", parsedArgs)
    } else if (parsedArgs.size() == 3) {
      val tmp = "position(" + parsedArgs.get(0) + " in substring(" +
        parsedArgs.get(1) + " from " + parsedArgs.get(2) + "))"
      buf
        .append("(")
        .append(parsedArgs.get(2))
        .append("*sign(")
        .append(tmp)
        .append(")+")
        .append(tmp)
        .append(")")
    } else {
      throw new PSQLException(
        GT.tr("{0} function takes two or three arguments.", "locate"),
        PSQLState.SYNTAX_ERROR
      )
    }
  }

  /** ltrim translation. */
  @throws[SQLException]
  def sqlltrim(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit =
    singleArgumentFunctionCall(buf, "trim(leading from ", "ltrim", parsedArgs)

  /** right to substring translation. */
  @throws[SQLException]
  def sqlright(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = {
    if (parsedArgs.size() != 2) {
      throw new PSQLException(
        GT.tr("{0} function takes two and only two arguments.", "right"),
        PSQLState.SYNTAX_ERROR
      )
    }
    buf.append("substring(")
    buf
      .append(parsedArgs.get(0))
      .append(" from (length(")
      .append(parsedArgs.get(0))
      .append(")+1-")
      .append(parsedArgs.get(1))
    buf.append("))")
  }

  /** rtrim translation. */
  @throws[SQLException]
  def sqlrtrim(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit =
    singleArgumentFunctionCall(buf, "trim(trailing from ", "rtrim", parsedArgs)

  /** space translation. */
  @throws[SQLException]
  def sqlspace(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = singleArgumentFunctionCall(buf, "repeat(' ',", "space", parsedArgs)

  /** substring to substr translation. */
  @throws[SQLException]
  def sqlsubstring(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = {
    val argSize = parsedArgs.size()
    if (argSize != 2 && argSize != 3) {
      throw new PSQLException(
        GT.tr("{0} function takes two or three arguments.", "substring"),
        PSQLState.SYNTAX_ERROR
      )
    }
    appendCall(buf, "substr(", ",", ")", parsedArgs)
  }

  /** ucase to upper translation. */
  @throws[SQLException]
  def sqlucase(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = singleArgumentFunctionCall(buf, "upper(", "ucase", parsedArgs)

  /** curdate to current_date translation. */
  @throws[SQLException]
  def sqlcurdate(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = zeroArgumentFunctionCall(buf, "current_date", "curdate", parsedArgs)

  /** curtime to current_time translation. */
  @throws[SQLException]
  def sqlcurtime(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = zeroArgumentFunctionCall(buf, "current_time", "curtime", parsedArgs)

  /** dayname translation. */
  @throws[SQLException]
  def sqldayname(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = {
    if (parsedArgs.size() != 1) {
      throw new PSQLException(
        GT.tr("{0} function takes one and only one argument.", "dayname"),
        PSQLState.SYNTAX_ERROR
      )
    }
    appendCall(buf, "to_char(", ",", ",'Day')", parsedArgs)
  }

  /** dayofmonth translation. */
  @throws[SQLException]
  def sqldayofmonth(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit =
    singleArgumentFunctionCall(
      buf,
      "extract(day from ",
      "dayofmonth",
      parsedArgs
    )

  /** dayofweek translation adding 1 to postgresql function since we expect
    * values from 1 to 7.
    */
  @throws[SQLException]
  def sqldayofweek(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = {
    if (parsedArgs.size() != 1) {
      throw new PSQLException(
        GT.tr("{0} function takes one and only one argument.", "dayofweek"),
        PSQLState.SYNTAX_ERROR
      )
    }
    appendCall(buf, "extract(dow from ", ",", ")+1", parsedArgs)
  }

  /** dayofyear translation. */
  @throws[SQLException]
  def sqldayofyear(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit =
    singleArgumentFunctionCall(
      buf,
      "extract(doy from ",
      "dayofyear",
      parsedArgs
    )

  /** hour translation. */
  @throws[SQLException]
  def sqlhour(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit =
    singleArgumentFunctionCall(buf, "extract(hour from ", "hour", parsedArgs)

  /** minute translation. */
  @throws[SQLException]
  def sqlminute(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit =
    singleArgumentFunctionCall(
      buf,
      "extract(minute from ",
      "minute",
      parsedArgs
    )

  /** month translation. */
  @throws[SQLException]
  def sqlmonth(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit =
    singleArgumentFunctionCall(buf, "extract(month from ", "month", parsedArgs)

  /** monthname translation. */
  @throws[SQLException]
  def sqlmonthname(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = {
    if (parsedArgs.size() != 1) {
      throw new PSQLException(
        GT.tr("{0} function takes one and only one argument.", "monthname"),
        PSQLState.SYNTAX_ERROR
      )
    }
    appendCall(buf, "to_char(", ",", ",'Month')", parsedArgs)
  }

  /** quarter translation. */
  @throws[SQLException]
  def sqlquarter(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit =
    singleArgumentFunctionCall(
      buf,
      "extract(quarter from ",
      "quarter",
      parsedArgs
    )

  /** second translation. */
  @throws[SQLException]
  def sqlsecond(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit =
    singleArgumentFunctionCall(
      buf,
      "extract(second from ",
      "second",
      parsedArgs
    )

  /** week translation. */
  @throws[SQLException]
  def sqlweek(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit =
    singleArgumentFunctionCall(buf, "extract(week from ", "week", parsedArgs)

  /** year translation. */
  @throws[SQLException]
  def sqlyear(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit =
    singleArgumentFunctionCall(buf, "extract(year from ", "year", parsedArgs)

  /** time stamp add. */
  @throws[SQLException]
  def sqltimestampadd(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = {
    if (parsedArgs.size() != 3) {
      throw new PSQLException(
        GT.tr(
          "{0} function takes three and only three arguments.",
          "timestampadd"
        ),
        PSQLState.SYNTAX_ERROR
      )
    }
    buf.append('(')
    appendInterval(
      buf,
      parsedArgs.get(0).toString(),
      parsedArgs.get(1).toString()
    )
    buf.append('+').append(parsedArgs.get(2)).append(')')
  }

  @throws[SQLException]
  private def appendInterval(
      buf: StringBuilder,
      `type`: String,
      value: String
  ): Unit = {
    if (!isTsi(`type`)) {
      throw new PSQLException(
        GT.tr("Interval {0} not yet implemented", `type`),
        PSQLState.SYNTAX_ERROR
      )
    }
    if (
      appendSingleIntervalCast(buf, SQL_TSI_DAY, `type`, value, "day")
      || appendSingleIntervalCast(buf, SQL_TSI_SECOND, `type`, value, "second")
      || appendSingleIntervalCast(buf, SQL_TSI_HOUR, `type`, value, "hour")
      || appendSingleIntervalCast(buf, SQL_TSI_MINUTE, `type`, value, "minute")
      || appendSingleIntervalCast(buf, SQL_TSI_MONTH, `type`, value, "month")
      || appendSingleIntervalCast(buf, SQL_TSI_WEEK, `type`, value, "week")
      || appendSingleIntervalCast(buf, SQL_TSI_YEAR, `type`, value, "year")
    ) {
      return
    }
    if (areSameTsi(SQL_TSI_QUARTER, `type`)) {
      buf
        .append("CAST((")
        .append(value)
        .append("::int * 3) || ' month' as interval)")
      return
    }
    throw new PSQLException(
      GT.tr("Interval {0} not yet implemented", `type`),
      PSQLState.NOT_IMPLEMENTED
    )
  }

  private def appendSingleIntervalCast(
      buf: StringBuilder,
      cmp: String,
      `type`: String,
      value: String,
      pgType: String
  ): Boolean = {
    if (!areSameTsi(`type`, cmp)) return false
    buf.ensureCapacity(
      buf.length() + 5 + 4 + 14 + value.length() + pgType.length()
    )
    buf
      .append("CAST(")
      .append(value)
      .append("||' ")
      .append(pgType)
      .append("' as interval)")
    true
  }

  /** Compares two TSI intervals.
    *
    * @return
    *   true when both intervals are equal (case insensitive)
    */
  private def areSameTsi(a: String, b: String): Boolean =
    a.length() == b.length() && b.length() > SQL_TSI_ROOT.length() &&
      a.regionMatches(
        true,
        SQL_TSI_ROOT.length(),
        b,
        SQL_TSI_ROOT.length(),
        b.length() - SQL_TSI_ROOT.length()
      )

  /** Checks if the given input starts (case-insensitively) with
    * [[SQL_TSI_ROOT]].
    */
  private def isTsi(interval: String): Boolean =
    interval.regionMatches(true, 0, SQL_TSI_ROOT, 0, SQL_TSI_ROOT.length())

  /** time stamp diff. */
  @throws[SQLException]
  def sqltimestampdiff(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = {
    if (parsedArgs.size() != 3) {
      throw new PSQLException(
        GT.tr(
          "{0} function takes three and only three arguments.",
          "timestampdiff"
        ),
        PSQLState.SYNTAX_ERROR
      )
    }
    buf
      .append("extract( ")
      .append(constantToDatePart(parsedArgs.get(0).toString()))
      .append(" from (")
      .append(parsedArgs.get(2))
      .append("-")
      .append(parsedArgs.get(1))
      .append("))")
  }

  @throws[SQLException]
  private def constantToDatePart(`type`: String): String = {
    if (!isTsi(`type`)) {
      throw new PSQLException(
        GT.tr("Interval {0} not yet implemented", `type`),
        PSQLState.SYNTAX_ERROR
      )
    }
    if (areSameTsi(SQL_TSI_DAY, `type`)) "day"
    else if (areSameTsi(SQL_TSI_SECOND, `type`)) "second"
    else if (areSameTsi(SQL_TSI_HOUR, `type`)) "hour"
    else if (areSameTsi(SQL_TSI_MINUTE, `type`)) "minute"
    else
      throw new PSQLException(
        GT.tr("Interval {0} not yet implemented", `type`),
        PSQLState.SYNTAX_ERROR
      )
    // See http://archives.postgresql.org/pgsql-jdbc/2006-03/msg00096.php
  }

  /** database translation. */
  @throws[SQLException]
  def sqldatabase(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit =
    zeroArgumentFunctionCall(buf, "current_database()", "database", parsedArgs)

  /** ifnull translation. */
  @throws[SQLException]
  def sqlifnull(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = twoArgumentsFunctionCall(buf, "coalesce(", "ifnull", parsedArgs)

  /** user translation. */
  @throws[SQLException]
  def sqluser(
      buf: StringBuilder,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = zeroArgumentFunctionCall(buf, "user", "user", parsedArgs)

  @throws[PSQLException]
  private def zeroArgumentFunctionCall(
      buf: StringBuilder,
      call: String,
      functionName: String,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = {
    if (!parsedArgs.isEmpty()) {
      throw new PSQLException(
        GT.tr("{0} function doesn''t take any argument.", functionName),
        PSQLState.SYNTAX_ERROR
      )
    }
    buf.append(call)
  }

  @throws[PSQLException]
  private def singleArgumentFunctionCall(
      buf: StringBuilder,
      call: String,
      functionName: String,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = {
    if (parsedArgs.size() != 1) {
      throw new PSQLException(
        GT.tr("{0} function takes one and only one argument.", functionName),
        PSQLState.SYNTAX_ERROR
      )
    }
    val arg0 = parsedArgs.get(0)
    buf.ensureCapacity(buf.length() + call.length() + arg0.length() + 1)
    buf.append(call).append(arg0).append(')')
  }

  @throws[PSQLException]
  private def twoArgumentsFunctionCall(
      buf: StringBuilder,
      call: String,
      functionName: String,
      parsedArgs: JList[? <: CharSequence]
  ): Unit = {
    if (parsedArgs.size() != 2) {
      throw new PSQLException(
        GT.tr("{0} function takes two and only two arguments.", functionName),
        PSQLState.SYNTAX_ERROR
      )
    }
    appendCall(buf, call, ",", ")", parsedArgs)
  }

  /** Appends `begin arg0 separator arg1 ... separator end` to the input
    * StringBuilder.
    */
  def appendCall(
      sb: StringBuilder,
      begin: String,
      separator: String,
      end: String,
      args: JList[? <: CharSequence]
  ): Unit = {
    var size = begin.length()
    val numberOfArguments = args.size()
    var i = 0
    while (i < numberOfArguments) {
      size += args.get(i).length()
      i += 1
    }
    size += separator.length() * (numberOfArguments - 1)
    sb.ensureCapacity(sb.length() + size + 1)
    sb.append(begin)
    i = 0
    while (i < numberOfArguments) {
      if (i > 0) sb.append(separator)
      sb.append(args.get(i))
      i += 1
    }
    sb.append(end)
  }
}
