/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.core.v3.SqlSerializationContext

/** Represents a query that is ready for execution by backend. The main
  * difference from JDBC is ? are replaced with $1, $2, etc.
  */
class NativeQuery(
    val nativeSql: String,
    bindPositions0: Array[Int] | Null,
    val multiStatement: Boolean,
    val command: SqlCommand
) {

  val bindPositions: Array[Int] =
    if (bindPositions0 == null || bindPositions0.length == 0) NativeQuery.NO_BINDS
    else bindPositions0

  def this(nativeSql: String, dml: SqlCommand) =
    this(nativeSql, NativeQuery.NO_BINDS, true, dml)

  /** Returns string representation of the query, substituting particular
    * parameter values for parameter placeholders.
    *
    * @param parameters
    *   a ParameterList returned by this Query's {@link Query#createParameterList}
    *   method, or {@code null} to leave the parameter placeholders
    *   unsubstituted.
    * @return
    *   a human-readable representation of this query
    */
  def toString(parameters: ParameterList | Null): String =
    toString(parameters, SqlSerializationContext.of(true, true))

  /** Returns string representation of the query, substituting particular
    * parameter values for parameter placeholders.
    *
    * @param parameters
    *   a ParameterList returned by this Query's {@link Query#createParameterList}
    *   method, or {@code null} to leave the parameter placeholders
    *   unsubstituted.
    * @param context
    *   specifies configuration for converting the parameters to string
    * @return
    *   a human-readable representation of this query
    */
  def toString(parameters: ParameterList | Null, context: SqlSerializationContext): String = {
    if (bindPositions.length == 0) {
      return nativeSql
    }

    var queryLength = nativeSql.length()
    val params = new Array[String](bindPositions.length)
    var i = 1
    while (i <= bindPositions.length) {
      val param = if (parameters == null) "?" else parameters.toString(i, context)
      params(i - 1) = param
      queryLength += param.length() - NativeQuery.bindName(i).length()
      i += 1
    }

    // Scala: java.lang.StringBuilder as in pgjdbc. scala.collection.mutable.StringBuilder has no
    // append(CharSequence, start, end): the 3-argument calls below would be auto-tupled into
    // append(Object) and append "(sql,start,end)" instead of the substring.
    val sbuf = new java.lang.StringBuilder(queryLength)
    sbuf.append(nativeSql, 0, bindPositions(0))
    i = 1
    while (i <= bindPositions.length) {
      sbuf.append(params(i - 1))
      val nextBind = if (i < bindPositions.length) bindPositions(i) else nativeSql.length()
      sbuf.append(nativeSql, bindPositions(i - 1) + NativeQuery.bindName(i).length(), nextBind)
      i += 1
    }
    sbuf.toString()
  }

  def getCommand(): SqlCommand = command
}

object NativeQuery {
  private val BIND_NAMES: Array[String] = new Array[String](128 * 10)
  private val NO_BINDS: Array[Int] = new Array[Int](0)

  locally {
    var i = 1
    while (i < BIND_NAMES.length) {
      BIND_NAMES(i) = "$" + i
      i += 1
    }
  }

  /** Returns $1, $2, etc names of bind variables used by backend.
    *
    * @param index
    *   index of a bind variable
    * @return
    *   bind variable name
    */
  def bindName(index: Int): String =
    if (index < BIND_NAMES.length) BIND_NAMES(index) else "$" + index

  def appendBindName(sb: java.lang.StringBuilder, index: Int): java.lang.StringBuilder = {
    if (index < BIND_NAMES.length) {
      return sb.append(bindName(index))
    }
    sb.append('$')
    sb.append(index)
    sb
  }

  /** Calculate the text length required for the given number of bind
    * variables including dollars. Do this to avoid repeated calls to
    * AbstractStringBuilder.expandCapacity(...) and Arrays.copyOf
    *
    * @param bindCount
    *   total number of parameters in a query
    * @return
    *   int total character length for $xyz kind of binds
    */
  def calculateBindLength(bindCount0: Int): Int = {
    var bindCount = bindCount0
    var res = 0
    var bindLen = 2 // $1
    var maxBindsOfLen = 9 // $0 .. $9
    while (bindCount > 0) {
      val numBinds = Math.min(maxBindsOfLen, bindCount)
      bindCount -= numBinds
      res += bindLen * numBinds
      bindLen += 1
      maxBindsOfLen *= 10 // $0..$9 (9 items) -> $10..$99 (90 items)
    }
    res
  }
}
