/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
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
import java.lang.reflect.Method
import java.sql.SQLException
import java.util.{List => JList, Locale}

/** This class stores supported escaped function.
  *
  * @author
  *   Xavier Poinsard
  * @deprecated
  *   see [[EscapedFunctions2]]
  */
@deprecated("see EscapedFunctions2", since = "")
object EscapedFunctions {
  // numeric functions names
  final val ABS = "abs"
  final val ACOS = "acos"
  final val ASIN = "asin"
  final val ATAN = "atan"
  final val ATAN2 = "atan2"
  final val CEILING = "ceiling"
  final val COS = "cos"
  final val COT = "cot"
  final val DEGREES = "degrees"
  final val EXP = "exp"
  final val FLOOR = "floor"
  final val LOG = "log"
  final val LOG10 = "log10"
  final val MOD = "mod"
  final val PI = "pi"
  final val POWER = "power"
  final val RADIANS = "radians"
  final val ROUND = "round"
  final val SIGN = "sign"
  final val SIN = "sin"
  final val SQRT = "sqrt"
  final val TAN = "tan"
  final val TRUNCATE = "truncate"

  // string function names
  final val ASCII = "ascii"
  final val CHAR = "char"
  final val CONCAT = "concat"
  final val INSERT = "insert" // change arguments order
  final val LCASE = "lcase"
  final val LEFT = "left"
  final val LENGTH = "length"
  final val LOCATE = "locate" // the 3 args version duplicate args
  final val LTRIM = "ltrim"
  final val REPEAT = "repeat"
  final val REPLACE = "replace"
  final val RIGHT = "right" // duplicate args
  final val RTRIM = "rtrim"
  final val SPACE = "space"
  final val SUBSTRING = "substring"
  final val UCASE = "ucase"
  // soundex is implemented on the server side by
  // the contrib/fuzzystrmatch module. We provide a translation
  // for this in the driver, but since we don't want to bother with run
  // time detection of this module's installation we don't report this
  // method as supported in DatabaseMetaData.
  // difference is currently unsupported entirely.

  // date time function names
  final val CURDATE = "curdate"
  final val CURTIME = "curtime"
  final val DAYNAME = "dayname"
  final val DAYOFMONTH = "dayofmonth"
  final val DAYOFWEEK = "dayofweek"
  final val DAYOFYEAR = "dayofyear"
  final val HOUR = "hour"
  final val MINUTE = "minute"
  final val MONTH = "month"
  final val MONTHNAME = "monthname"
  final val NOW = "now"
  final val QUARTER = "quarter"
  final val SECOND = "second"
  final val WEEK = "week"
  final val YEAR = "year"
  // for timestampadd and timestampdiff the fractional part of second is not
  // supported by the backend
  // timestampdiff is very partially supported
  final val TIMESTAMPADD = "timestampadd"
  final val TIMESTAMPDIFF = "timestampdiff"

  // constants for timestampadd and timestampdiff
  final val SQL_TSI_ROOT = "SQL_TSI_"
  final val SQL_TSI_DAY = "DAY"
  final val SQL_TSI_FRAC_SECOND = "FRAC_SECOND"
  final val SQL_TSI_HOUR = "HOUR"
  final val SQL_TSI_MINUTE = "MINUTE"
  final val SQL_TSI_MONTH = "MONTH"
  final val SQL_TSI_QUARTER = "QUARTER"
  final val SQL_TSI_SECOND = "SECOND"
  final val SQL_TSI_WEEK = "WEEK"
  final val SQL_TSI_YEAR = "YEAR"

  // system functions
  final val DATABASE = "database"
  final val IFNULL = "ifnull"
  final val USER = "user"

  // Scala Native: pgjdbc keeps `functionMap`, built by `createFunctionMap()` from
  // `EscapedFunctions.class.getDeclaredMethods()` (every `sql*` method, keyed by its lower-cased name).
  // Scala Native has no runtime reflection and cannot produce `java.lang.reflect.Method` instances,
  // so the map cannot exist and `getFunction` finds nothing. The class is deprecated and unused by
  // the driver (`EscapedFunctions2` is the active implementation, which pgjdbc also uses).

  /** get Method object implementing the given function.
    *
    * @param functionName
    *   name of the searched function
    * @return
    *   a Method object or null if not found (Scala Native: always null, see above)
    */
  def getFunction(functionName: String): Method | Null = null

  // ** numeric functions translations **

  /** ceiling to ceil translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlceiling(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("ceil(", "ceiling", parsedArgs)

  /** log to ln translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqllog(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("ln(", "log", parsedArgs)

  /** log10 to log translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqllog10(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("log(", "log10", parsedArgs)

  /** power to pow translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlpower(parsedArgs: JList[?]): String =
    twoArgumentsFunctionCall("pow(", "power", parsedArgs)

  /** truncate to trunc translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqltruncate(parsedArgs: JList[?]): String =
    twoArgumentsFunctionCall("trunc(", "truncate", parsedArgs)

  // ** string functions translations **

  /** char to chr translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlchar(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("chr(", "char", parsedArgs)

  /** concat translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    */
  def sqlconcat(parsedArgs: JList[?]): String = {
    val buf = new StringBuilder()
    buf.append('(')
    var iArg = 0
    while (iArg < parsedArgs.size()) {
      buf.append(parsedArgs.get(iArg))
      if (iArg != (parsedArgs.size() - 1)) buf.append(" || ")
      iArg += 1
    }
    buf.append(')').toString()
  }

  /** insert to overlay translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlinsert(parsedArgs: JList[?]): String = {
    if (parsedArgs.size() != 4) {
      throw new PSQLException(
        GT.tr("{0} function takes four and only four argument.", "insert"),
        PSQLState.SYNTAX_ERROR
      )
    }
    val buf = new StringBuilder()
    buf.append("overlay(")
    buf
      .append(parsedArgs.get(0))
      .append(" placing ")
      .append(parsedArgs.get(3))
    buf
      .append(" from ")
      .append(parsedArgs.get(1))
      .append(" for ")
      .append(parsedArgs.get(2))
    buf.append(')').toString()
  }

  /** lcase to lower translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqllcase(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("lower(", "lcase", parsedArgs)

  /** left to substring translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlleft(parsedArgs: JList[?]): String = {
    if (parsedArgs.size() != 2) {
      throw new PSQLException(
        GT.tr("{0} function takes two and only two arguments.", "left"),
        PSQLState.SYNTAX_ERROR
      )
    }
    val buf = new StringBuilder()
    buf.append("substring(")
    buf
      .append(parsedArgs.get(0))
      .append(" for ")
      .append(parsedArgs.get(1))
    buf.append(')').toString()
  }

  /** length translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqllength(parsedArgs: JList[?]): String = {
    if (parsedArgs.size() != 1) {
      throw new PSQLException(
        GT.tr("{0} function takes one and only one argument.", "length"),
        PSQLState.SYNTAX_ERROR
      )
    }
    val buf = new StringBuilder()
    buf.append("length(trim(trailing from ")
    buf.append(parsedArgs.get(0))
    buf.append("))").toString()
  }

  /** locate translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqllocate(parsedArgs: JList[?]): String = {
    if (parsedArgs.size() == 2) {
      "position(" + parsedArgs.get(0) + " in " +
        parsedArgs.get(1) + ")"
    } else if (parsedArgs.size() == 3) {
      val tmp = "position(" + parsedArgs.get(0) +
        " in substring(" + parsedArgs.get(1) + " from " +
        parsedArgs.get(2) + "))"
      "(" + parsedArgs.get(2) + "*sign(" + tmp + ")+" + tmp + ")"
    } else {
      throw new PSQLException(
        GT.tr("{0} function takes two or three arguments.", "locate"),
        PSQLState.SYNTAX_ERROR
      )
    }
  }

  /** ltrim translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlltrim(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("trim(leading from ", "ltrim", parsedArgs)

  /** right to substring translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlright(parsedArgs: JList[?]): String = {
    if (parsedArgs.size() != 2) {
      throw new PSQLException(
        GT.tr("{0} function takes two and only two arguments.", "right"),
        PSQLState.SYNTAX_ERROR
      )
    }
    val buf = new StringBuilder()
    buf.append("substring(")
    buf
      .append(parsedArgs.get(0))
      .append(" from (length(")
      .append(parsedArgs.get(0))
      .append(")+1-")
      .append(parsedArgs.get(1))
    buf.append("))").toString()
  }

  /** rtrim translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlrtrim(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("trim(trailing from ", "rtrim", parsedArgs)

  /** space translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlspace(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("repeat(' ',", "space", parsedArgs)

  /** substring to substr translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlsubstring(parsedArgs: JList[?]): String = {
    if (parsedArgs.size() == 2) {
      "substr(" + parsedArgs.get(0) + "," +
        parsedArgs.get(1) + ")"
    } else if (parsedArgs.size() == 3) {
      "substr(" + parsedArgs.get(0) + "," +
        parsedArgs.get(1) + "," +
        parsedArgs.get(2) + ")"
    } else {
      throw new PSQLException(
        GT.tr("{0} function takes two or three arguments.", "substring"),
        PSQLState.SYNTAX_ERROR
      )
    }
  }

  /** ucase to upper translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlucase(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("upper(", "ucase", parsedArgs)

  /** curdate to current_date translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlcurdate(parsedArgs: JList[?]): String = {
    if (!parsedArgs.isEmpty()) {
      throw new PSQLException(
        GT.tr("{0} function doesn''t take any argument.", "curdate"),
        PSQLState.SYNTAX_ERROR
      )
    }
    "current_date"
  }

  /** curtime to current_time translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlcurtime(parsedArgs: JList[?]): String = {
    if (!parsedArgs.isEmpty()) {
      throw new PSQLException(
        GT.tr("{0} function doesn''t take any argument.", "curtime"),
        PSQLState.SYNTAX_ERROR
      )
    }
    "current_time"
  }

  /** dayname translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqldayname(parsedArgs: JList[?]): String = {
    if (parsedArgs.size() != 1) {
      throw new PSQLException(
        GT.tr("{0} function takes one and only one argument.", "dayname"),
        PSQLState.SYNTAX_ERROR
      )
    }
    "to_char(" + parsedArgs.get(0) + ",'Day')"
  }

  /** dayofmonth translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqldayofmonth(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("extract(day from ", "dayofmonth", parsedArgs)

  /** dayofweek translation adding 1 to postgresql function since we expect values from 1 to 7.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqldayofweek(parsedArgs: JList[?]): String = {
    if (parsedArgs.size() != 1) {
      throw new PSQLException(
        GT.tr("{0} function takes one and only one argument.", "dayofweek"),
        PSQLState.SYNTAX_ERROR
      )
    }
    "extract(dow from " + parsedArgs.get(0) + ")+1"
  }

  /** dayofyear translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqldayofyear(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("extract(doy from ", "dayofyear", parsedArgs)

  /** hour translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlhour(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("extract(hour from ", "hour", parsedArgs)

  /** minute translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlminute(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("extract(minute from ", "minute", parsedArgs)

  /** month translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlmonth(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("extract(month from ", "month", parsedArgs)

  /** monthname translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlmonthname(parsedArgs: JList[?]): String = {
    if (parsedArgs.size() != 1) {
      throw new PSQLException(
        GT.tr("{0} function takes one and only one argument.", "monthname"),
        PSQLState.SYNTAX_ERROR
      )
    }
    "to_char(" + parsedArgs.get(0) + ",'Month')"
  }

  /** quarter translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlquarter(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("extract(quarter from ", "quarter", parsedArgs)

  /** second translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlsecond(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("extract(second from ", "second", parsedArgs)

  /** week translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlweek(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("extract(week from ", "week", parsedArgs)

  /** year translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlyear(parsedArgs: JList[?]): String =
    singleArgumentFunctionCall("extract(year from ", "year", parsedArgs)

  /** time stamp add.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqltimestampadd(parsedArgs: JList[?]): String = {
    if (parsedArgs.size() != 3) {
      throw new PSQLException(
        GT.tr(
          "{0} function takes three and only three arguments.",
          "timestampadd"
        ),
        PSQLState.SYNTAX_ERROR
      )
    }
    val interval = constantToInterval(
      parsedArgs.get(0).toString(),
      parsedArgs.get(1).toString()
    )
    val buf = new StringBuilder()
    buf.append("(").append(interval).append("+")
    buf.append(parsedArgs.get(2)).append(")")
    buf.toString()
  }

  @throws[SQLException]
  private def constantToInterval(`type`: String, value: String): String = {
    if (!`type`.startsWith(SQL_TSI_ROOT)) {
      throw new PSQLException(
        GT.tr("Interval {0} not yet implemented", `type`),
        PSQLState.SYNTAX_ERROR
      )
    }
    val shortType = `type`.substring(SQL_TSI_ROOT.length())
    if (SQL_TSI_DAY.equalsIgnoreCase(shortType)) {
      "CAST(" + value + " || ' day' as interval)"
    } else if (SQL_TSI_SECOND.equalsIgnoreCase(shortType)) {
      "CAST(" + value + " || ' second' as interval)"
    } else if (SQL_TSI_HOUR.equalsIgnoreCase(shortType)) {
      "CAST(" + value + " || ' hour' as interval)"
    } else if (SQL_TSI_MINUTE.equalsIgnoreCase(shortType)) {
      "CAST(" + value + " || ' minute' as interval)"
    } else if (SQL_TSI_MONTH.equalsIgnoreCase(shortType)) {
      "CAST(" + value + " || ' month' as interval)"
    } else if (SQL_TSI_QUARTER.equalsIgnoreCase(shortType)) {
      "CAST((" + value + "::int * 3) || ' month' as interval)"
    } else if (SQL_TSI_WEEK.equalsIgnoreCase(shortType)) {
      "CAST(" + value + " || ' week' as interval)"
    } else if (SQL_TSI_YEAR.equalsIgnoreCase(shortType)) {
      "CAST(" + value + " || ' year' as interval)"
    } else if (SQL_TSI_FRAC_SECOND.equalsIgnoreCase(shortType)) {
      throw new PSQLException(
        GT.tr("Interval {0} not yet implemented", "SQL_TSI_FRAC_SECOND"),
        PSQLState.SYNTAX_ERROR
      )
    } else {
      throw new PSQLException(
        GT.tr("Interval {0} not yet implemented", `type`),
        PSQLState.SYNTAX_ERROR
      )
    }
  }

  /** time stamp diff.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqltimestampdiff(parsedArgs: JList[?]): String = {
    if (parsedArgs.size() != 3) {
      throw new PSQLException(
        GT.tr(
          "{0} function takes three and only three arguments.",
          "timestampdiff"
        ),
        PSQLState.SYNTAX_ERROR
      )
    }
    val datePart = constantToDatePart(parsedArgs.get(0).toString())
    val buf = new StringBuilder()
    buf
      .append("extract( ")
      .append(datePart)
      .append(" from (")
      .append(parsedArgs.get(2))
      .append("-")
      .append(parsedArgs.get(1))
      .append("))")
    buf.toString()
  }

  @throws[SQLException]
  private def constantToDatePart(`type`: String): String = {
    if (!`type`.startsWith(SQL_TSI_ROOT)) {
      throw new PSQLException(
        GT.tr("Interval {0} not yet implemented", `type`),
        PSQLState.SYNTAX_ERROR
      )
    }
    val shortType = `type`.substring(SQL_TSI_ROOT.length())
    if (SQL_TSI_DAY.equalsIgnoreCase(shortType)) "day"
    else if (SQL_TSI_SECOND.equalsIgnoreCase(shortType)) "second"
    else if (SQL_TSI_HOUR.equalsIgnoreCase(shortType)) "hour"
    else if (SQL_TSI_MINUTE.equalsIgnoreCase(shortType)) "minute"
    else if (SQL_TSI_FRAC_SECOND.equalsIgnoreCase(shortType)) {
      throw new PSQLException(
        GT.tr("Interval {0} not yet implemented", "SQL_TSI_FRAC_SECOND"),
        PSQLState.SYNTAX_ERROR
      )
    } else {
      throw new PSQLException(
        GT.tr("Interval {0} not yet implemented", `type`),
        PSQLState.SYNTAX_ERROR
      )
    }
    // See http://archives.postgresql.org/pgsql-jdbc/2006-03/msg00096.php
    /*
     * else if (SQL_TSI_MONTH.equalsIgnoreCase(shortType)) return "month"; else
     * if (SQL_TSI_QUARTER.equalsIgnoreCase(shortType)) return "quarter"; else
     * if (SQL_TSI_WEEK.equalsIgnoreCase(shortType)) return "week"; else if
     * (SQL_TSI_YEAR.equalsIgnoreCase(shortType)) return "year";
     */
  }

  /** database translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqldatabase(parsedArgs: JList[?]): String = {
    if (!parsedArgs.isEmpty()) {
      throw new PSQLException(
        GT.tr("{0} function doesn''t take any argument.", "database"),
        PSQLState.SYNTAX_ERROR
      )
    }
    "current_database()"
  }

  /** ifnull translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqlifnull(parsedArgs: JList[?]): String =
    twoArgumentsFunctionCall("coalesce(", "ifnull", parsedArgs)

  /** user translation.
    *
    * @param parsedArgs
    *   arguments
    * @return
    *   sql call
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def sqluser(parsedArgs: JList[?]): String = {
    if (!parsedArgs.isEmpty()) {
      throw new PSQLException(
        GT.tr("{0} function doesn''t take any argument.", "user"),
        PSQLState.SYNTAX_ERROR
      )
    }
    "user"
  }

  @throws[PSQLException]
  private def singleArgumentFunctionCall(
      call: String,
      functionName: String,
      parsedArgs: JList[?]
  ): String = {
    if (parsedArgs.size() != 1) {
      throw new PSQLException(
        GT.tr("{0} function takes one and only one argument.", functionName),
        PSQLState.SYNTAX_ERROR
      )
    }
    val buf = new StringBuilder()
    buf.append(call)
    buf.append(parsedArgs.get(0))
    buf.append(')').toString()
  }

  @throws[PSQLException]
  private def twoArgumentsFunctionCall(
      call: String,
      functionName: String,
      parsedArgs: JList[?]
  ): String = {
    if (parsedArgs.size() != 2) {
      throw new PSQLException(
        GT.tr("{0} function takes two and only two arguments.", functionName),
        PSQLState.SYNTAX_ERROR
      )
    }
    val buf = new StringBuilder()
    buf.append(call)
    buf
      .append(parsedArgs.get(0))
      .append(',')
      .append(parsedArgs.get(1))
    buf.append(')').toString()
  }
}
