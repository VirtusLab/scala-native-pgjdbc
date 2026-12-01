/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.util.GT
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

import java.lang.StringBuilder
import java.sql.SQLException
import java.util.{List => JList}
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentMap

/** This class stores supported escaped function. Note: this is a pgjdbc-internal class, so it is not
  * supposed to be used outside of the driver.
  */
object EscapedFunctions2 {

  // Scala Native: pgjdbc stores java.lang.reflect.Method objects and Parser calls Method.invoke.
  // Scala Native has no method reflection, so a function value with the same signature as the
  // public static sqlXXX(StringBuilder, List<? extends CharSequence>) methods stands in for Method.
  // The buffer is java.lang.StringBuilder, as in pgjdbc's public signatures.
  type FunctionHandler = (StringBuilder, JList[? <: CharSequence]) => Unit

  // constants for timestampadd and timestampdiff
  private final val SQL_TSI_ROOT = "SQL_TSI_"
  private final val SQL_TSI_DAY = "SQL_TSI_DAY"
  @annotation.unused
  private final val SQL_TSI_FRAC_SECOND = "SQL_TSI_FRAC_SECOND"
  private final val SQL_TSI_HOUR = "SQL_TSI_HOUR"
  private final val SQL_TSI_MINUTE = "SQL_TSI_MINUTE"
  private final val SQL_TSI_MONTH = "SQL_TSI_MONTH"
  private final val SQL_TSI_QUARTER = "SQL_TSI_QUARTER"
  private final val SQL_TSI_SECOND = "SQL_TSI_SECOND"
  private final val SQL_TSI_WEEK = "SQL_TSI_WEEK"
  private final val SQL_TSI_YEAR = "SQL_TSI_YEAR"

  // Scala Native: stands in for EscapedFunctions2.class.getMethods(). Lists every public static
  // method of the class whose name starts with "sql", by its Java name, in declaration order.
  private val METHODS: Array[(String, FunctionHandler)] = Array(
    ("sqlceiling", sqlceiling),
    ("sqllog", sqllog),
    ("sqllog10", sqllog10),
    ("sqlpower", sqlpower),
    ("sqltruncate", sqltruncate),
    ("sqlchar", sqlchar),
    ("sqlconcat", sqlconcat),
    ("sqlinsert", sqlinsert),
    ("sqllcase", sqllcase),
    ("sqlleft", sqlleft),
    ("sqllength", sqllength),
    ("sqllocate", sqllocate),
    ("sqlltrim", sqlltrim),
    ("sqlright", sqlright),
    ("sqlrtrim", sqlrtrim),
    ("sqlspace", sqlspace),
    ("sqlsubstring", sqlsubstring),
    ("sqlucase", sqlucase),
    ("sqlcurdate", sqlcurdate),
    ("sqlcurtime", sqlcurtime),
    ("sqldayname", sqldayname),
    ("sqldayofmonth", sqldayofmonth),
    ("sqldayofweek", sqldayofweek),
    ("sqldayofyear", sqldayofyear),
    ("sqlhour", sqlhour),
    ("sqlminute", sqlminute),
    ("sqlmonth", sqlmonth),
    ("sqlmonthname", sqlmonthname),
    ("sqlquarter", sqlquarter),
    ("sqlsecond", sqlsecond),
    ("sqlweek", sqlweek),
    ("sqlyear", sqlyear),
    ("sqltimestampadd", sqltimestampadd),
    ("sqltimestampdiff", sqltimestampdiff),
    ("sqldatabase", sqldatabase),
    ("sqlifnull", sqlifnull),
    ("sqluser", sqluser)
  )

  /** storage for functions implementations
    */
  private val FUNCTION_MAP: ConcurrentMap[String, FunctionHandler] = createFunctionMap("sql")

  private def createFunctionMap(prefix: String): ConcurrentMap[String, FunctionHandler] = {
    val methods = METHODS
    val functionMap: ConcurrentMap[String, FunctionHandler] =
      new ConcurrentHashMap[String, FunctionHandler](methods.length * 2)
    for ((methodName, method) <- methods) {
      if (methodName.startsWith(prefix)) {
        functionMap.put(methodName.substring(prefix.length()).toLowerCase(Locale.US), method)
      }
    }
    functionMap
  }

  /** get Method object implementing the given function
    *
    * @param functionName
    *   name of the searched function
    * @return
    *   a Method object or null if not found
    */
  def getFunction(functionName: String): FunctionHandler | Null = {
    var method: FunctionHandler | Null = FUNCTION_MAP.get(functionName)
    if (method != null) {
      return method
    }
    // FIXME: this probably should not use the US locale
    val nameLower = functionName.toLowerCase(Locale.US)
    if (nameLower.equals(functionName)) {
      // Input name was in lower case, the function is not there
      return null
    }
    method = FUNCTION_MAP.get(nameLower)
    if (method != null && FUNCTION_MAP.size() < 1000) {
      // Avoid OutOfMemoryError in case input function names are randomized
      // The number of methods is finite, however the number of upper-lower case combinations
      // is quite a few (e.g. substr, Substr, sUbstr, SUbstr, etc).
      FUNCTION_MAP.putIfAbsent(functionName, method)
    }
    method
  }

  // ** numeric functions translations **

  /** ceiling to ceil translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlceiling(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "ceil(", "ceiling", parsedArgs)
  }

  /** log to ln translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqllog(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "ln(", "log", parsedArgs)
  }

  /** log10 to log translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqllog10(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "log(", "log10", parsedArgs)
  }

  /** power to pow translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlpower(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    twoArgumentsFunctionCall(buf, "pow(", "power", parsedArgs)
  }

  /** truncate to trunc translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqltruncate(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    twoArgumentsFunctionCall(buf, "trunc(", "truncate", parsedArgs)
  }

  // ** string functions translations **

  /** char to chr translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlchar(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "chr(", "char", parsedArgs)
  }

  /** concat translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    */
  def sqlconcat(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    appendCall(buf, "(", "||", ")", parsedArgs)
  }

  /** insert to overlay translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlinsert(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    if (parsedArgs.size() != 4) {
      throw new PSQLException(
        GT.tr("{0} function takes four and only four argument.", "insert"),
        PSQLState.SYNTAX_ERROR
      )
    }
    buf.append("overlay(")
    buf.append(parsedArgs.get(0)).append(" placing ").append(parsedArgs.get(3))
    buf.append(" from ").append(parsedArgs.get(1)).append(" for ").append(parsedArgs.get(2))
    buf.append(')')
  }

  /** lcase to lower translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqllcase(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "lower(", "lcase", parsedArgs)
  }

  /** left to substring translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlleft(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    if (parsedArgs.size() != 2) {
      throw new PSQLException(
        GT.tr("{0} function takes two and only two arguments.", "left"),
        PSQLState.SYNTAX_ERROR
      )
    }
    appendCall(buf, "substring(", " for ", ")", parsedArgs)
  }

  /** length translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqllength(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    if (parsedArgs.size() != 1) {
      throw new PSQLException(
        GT.tr("{0} function takes one and only one argument.", "length"),
        PSQLState.SYNTAX_ERROR
      )
    }
    appendCall(buf, "length(trim(trailing from ", "", "))", parsedArgs)
  }

  /** locate translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqllocate(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    if (parsedArgs.size() == 2) {
      appendCall(buf, "position(", " in ", ")", parsedArgs)
    } else if (parsedArgs.size() == 3) {
      val tmp = "position(" + parsedArgs.get(0) + " in substring(" + parsedArgs.get(1) + " from " +
        parsedArgs.get(2) + "))"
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

  /** ltrim translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlltrim(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "trim(leading from ", "ltrim", parsedArgs)
  }

  /** right to substring translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlright(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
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

  /** rtrim translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlrtrim(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "trim(trailing from ", "rtrim", parsedArgs)
  }

  /** space translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlspace(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "repeat(' ',", "space", parsedArgs)
  }

  /** substring to substr translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlsubstring(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    val argSize = parsedArgs.size()
    if (argSize != 2 && argSize != 3) {
      throw new PSQLException(
        GT.tr("{0} function takes two or three arguments.", "substring"),
        PSQLState.SYNTAX_ERROR
      )
    }
    appendCall(buf, "substr(", ",", ")", parsedArgs)
  }

  /** ucase to upper translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlucase(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "upper(", "ucase", parsedArgs)
  }

  /** curdate to current_date translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlcurdate(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    zeroArgumentFunctionCall(buf, "current_date", "curdate", parsedArgs)
  }

  /** curtime to current_time translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlcurtime(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    zeroArgumentFunctionCall(buf, "current_time", "curtime", parsedArgs)
  }

  /** dayname translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqldayname(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    if (parsedArgs.size() != 1) {
      throw new PSQLException(
        GT.tr("{0} function takes one and only one argument.", "dayname"),
        PSQLState.SYNTAX_ERROR
      )
    }
    appendCall(buf, "to_char(", ",", ",'Day')", parsedArgs)
  }

  /** dayofmonth translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqldayofmonth(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "extract(day from ", "dayofmonth", parsedArgs)
  }

  /** dayofweek translation adding 1 to postgresql function since we expect values from 1 to 7
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqldayofweek(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    if (parsedArgs.size() != 1) {
      throw new PSQLException(
        GT.tr("{0} function takes one and only one argument.", "dayofweek"),
        PSQLState.SYNTAX_ERROR
      )
    }
    appendCall(buf, "extract(dow from ", ",", ")+1", parsedArgs)
  }

  /** dayofyear translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqldayofyear(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "extract(doy from ", "dayofyear", parsedArgs)
  }

  /** hour translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlhour(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "extract(hour from ", "hour", parsedArgs)
  }

  /** minute translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlminute(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "extract(minute from ", "minute", parsedArgs)
  }

  /** month translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlmonth(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "extract(month from ", "month", parsedArgs)
  }

  /** monthname translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlmonthname(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    if (parsedArgs.size() != 1) {
      throw new PSQLException(
        GT.tr("{0} function takes one and only one argument.", "monthname"),
        PSQLState.SYNTAX_ERROR
      )
    }
    appendCall(buf, "to_char(", ",", ",'Month')", parsedArgs)
  }

  /** quarter translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlquarter(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "extract(quarter from ", "quarter", parsedArgs)
  }

  /** second translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlsecond(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "extract(second from ", "second", parsedArgs)
  }

  /** week translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlweek(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "extract(week from ", "week", parsedArgs)
  }

  /** year translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlyear(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    singleArgumentFunctionCall(buf, "extract(year from ", "year", parsedArgs)
  }

  /** time stamp add
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqltimestampadd(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    if (parsedArgs.size() != 3) {
      throw new PSQLException(
        GT.tr("{0} function takes three and only three arguments.", "timestampadd"),
        PSQLState.SYNTAX_ERROR
      )
    }
    buf.append('(')
    appendInterval(buf, parsedArgs.get(0).toString(), parsedArgs.get(1).toString())
    buf.append('+').append(parsedArgs.get(2)).append(')')
  }

  @throws[SQLException]
  private def appendInterval(buf: StringBuilder, `type`: String, value: String): Unit = {
    if (!isTsi(`type`)) {
      throw new PSQLException(GT.tr("Interval {0} not yet implemented", `type`), PSQLState.SYNTAX_ERROR)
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
      buf.append("CAST((").append(value).append("::int * 3) || ' month' as interval)")
      return
    }
    throw new PSQLException(GT.tr("Interval {0} not yet implemented", `type`), PSQLState.NOT_IMPLEMENTED)
  }

  private def appendSingleIntervalCast(
      buf: StringBuilder,
      cmp: String,
      `type`: String,
      value: String,
      pgType: String
  ): Boolean = {
    if (!areSameTsi(`type`, cmp)) {
      return false
    }
    buf.ensureCapacity(buf.length() + 5 + 4 + 14 + value.length() + pgType.length())
    buf.append("CAST(").append(value).append("||' ").append(pgType).append("' as interval)")
    true
  }

  /** Compares two TSI intervals. It is
    * @param a
    *   first interval to compare
    * @param b
    *   second interval to compare
    * @return
    *   true when both intervals are equal (case insensitive)
    */
  private def areSameTsi(a: String, b: String): Boolean = {
    a.length() == b.length() && b.length() > SQL_TSI_ROOT.length() &&
    a.regionMatches(true, SQL_TSI_ROOT.length(), b, SQL_TSI_ROOT.length(), b.length() - SQL_TSI_ROOT.length())
  }

  /** Checks if given input starts with {@link #SQL_TSI_ROOT}
    * @param interval
    *   input string
    * @return
    *   true if interval.startsWithIgnoreCase(SQL_TSI_ROOT)
    */
  private def isTsi(interval: String): Boolean = {
    interval.regionMatches(true, 0, SQL_TSI_ROOT, 0, SQL_TSI_ROOT.length())
  }

  /** time stamp diff
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqltimestampdiff(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    if (parsedArgs.size() != 3) {
      throw new PSQLException(
        GT.tr("{0} function takes three and only three arguments.", "timestampdiff"),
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
      throw new PSQLException(GT.tr("Interval {0} not yet implemented", `type`), PSQLState.SYNTAX_ERROR)
    }
    if (areSameTsi(SQL_TSI_DAY, `type`)) {
      "day"
    } else if (areSameTsi(SQL_TSI_SECOND, `type`)) {
      "second"
    } else if (areSameTsi(SQL_TSI_HOUR, `type`)) {
      "hour"
    } else if (areSameTsi(SQL_TSI_MINUTE, `type`)) {
      "minute"
    } else {
      throw new PSQLException(GT.tr("Interval {0} not yet implemented", `type`), PSQLState.SYNTAX_ERROR)
    }
    // See http://archives.postgresql.org/pgsql-jdbc/2006-03/msg00096.php
    /*
     * else if (SQL_TSI_MONTH.equalsIgnoreCase(shortType)) return "month"; else if
     * (SQL_TSI_QUARTER.equalsIgnoreCase(shortType)) return "quarter"; else if
     * (SQL_TSI_WEEK.equalsIgnoreCase(shortType)) return "week"; else if
     * (SQL_TSI_YEAR.equalsIgnoreCase(shortType)) return "year";
     */
  }

  /** database translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqldatabase(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    zeroArgumentFunctionCall(buf, "current_database()", "database", parsedArgs)
  }

  /** ifnull translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlifnull(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    twoArgumentsFunctionCall(buf, "coalesce(", "ifnull", parsedArgs)
  }

  /** user translation
    *
    * @param buf
    *   The buffer to append into
    * @param parsedArgs
    *   arguments
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqluser(buf: StringBuilder, parsedArgs: JList[? <: CharSequence]): Unit = {
    zeroArgumentFunctionCall(buf, "user", "user", parsedArgs)
  }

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
    val arg0: CharSequence = parsedArgs.get(0)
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

  /** Appends {@code begin arg0 separator arg1 separator end} sequence to the input {@link
    * StringBuilder}
    * @param sb
    *   destination StringBuilder
    * @param begin
    *   begin string
    * @param separator
    *   separator string
    * @param end
    *   end string
    * @param args
    *   arguments
    */
  def appendCall(
      sb: StringBuilder,
      begin: String,
      separator: String,
      end: String,
      args: JList[? <: CharSequence]
  ): Unit = {
    var size = begin.length()
    // Typically just-in-time compiler would eliminate Iterator in case foreach is used,
    // however the code below uses indexed iteration to keep the code independent from
    // various JIT implementations (== avoid Iterator allocations even for not-so-smart JITs)
    // see https://bugs.openjdk.java.net/browse/JDK-8166840
    // see http://2016.jpoint.ru/talks/cheremin/ (video and slides)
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
      if (i > 0) {
        sb.append(separator)
      }
      sb.append(args.get(i))
      i += 1
    }
    sb.append(end)
  }
}
