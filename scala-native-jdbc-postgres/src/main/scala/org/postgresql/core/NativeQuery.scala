/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

package org.postgresql.core

import org.postgresql.core.v3.SqlSerializationContext

/** Represents a query that is ready for execution by backend. The main
  * difference from JDBC is ? are replaced with $1, $2, etc.
  */
class NativeQuery(
    val nativeSql: String,
    bindPos: Array[Int] | Null,
    val multiStatement: Boolean,
    val command: SqlCommand
) {

  val bindPositions: Array[Int] =
    if (bindPos == null || bindPos.length == 0) NativeQuery.NO_BINDS
    else bindPos

  def this(nativeSql: String, dml: SqlCommand) =
    this(nativeSql, null, true, dml)

  def toString(parameters: ParameterList | Null): String =
    toString(parameters, SqlSerializationContext.of(true, true))

  def toString(
      parameters: ParameterList | Null,
      context: SqlSerializationContext
  ): String = {
    if (bindPositions.length == 0) return nativeSql

    var queryLength = nativeSql.length()
    val params = new Array[String](bindPositions.length)
    var i = 1
    while (i <= bindPositions.length) {
      val param =
        if (parameters == null) "?" else parameters.toString(i, context)
      params(i - 1) = param
      queryLength += param.length() - NativeQuery.bindName(i).length()
      i += 1
    }

    val sbuf = new StringBuilder(queryLength)
    sbuf.append(nativeSql, 0, bindPositions(0))
    i = 1
    while (i <= bindPositions.length) {
      sbuf.append(params(i - 1))
      val nextBind =
        if (i < bindPositions.length) bindPositions(i) else nativeSql.length()
      sbuf.append(
        nativeSql,
        bindPositions(i - 1) + NativeQuery.bindName(i).length(),
        nextBind
      )
      i += 1
    }
    sbuf.toString()
  }

  def getCommand(): SqlCommand = command
}

object NativeQuery {
  private val NO_BINDS = new Array[Int](0)

  private val BIND_NAMES: Array[String] = {
    val arr = new Array[String](128 * 10)
    var i = 1
    while (i < arr.length) {
      arr(i) = "$" + i
      i += 1
    }
    arr
  }

  def bindName(index: Int): String =
    if (index < BIND_NAMES.length) BIND_NAMES(index) else "$" + index

  def appendBindName(sb: StringBuilder, index: Int): StringBuilder = {
    if (index < BIND_NAMES.length) {
      sb.append(bindName(index))
    } else {
      sb.append('$')
      sb.append(index)
    }
    sb
  }

  def calculateBindLength(bindCount: Int): Int = {
    var remaining = bindCount
    var res = 0
    var bindLen = 2
    var maxBindsOfLen = 9
    while (remaining > 0) {
      val numBinds = Math.min(maxBindsOfLen, remaining)
      remaining -= numBinds
      res += bindLen * numBinds
      bindLen += 1
      maxBindsOfLen *= 10
    }
    res
  }
}
