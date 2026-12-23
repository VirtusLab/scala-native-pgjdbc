/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3

import org.postgresql.core.{ParameterList, Query, SqlCommand}

import java.util.{Map as JMap}

/** V3 Query implementation for queries that involve multiple statements. We
  * split it up into one SimpleQuery per statement, and wrap the corresponding
  * per-statement SimpleParameterList objects in a CompositeParameterList.
  */
private[v3] class CompositeQuery(
    private val subqueries: Array[SimpleQuery],
    private val offsets: Array[Int]
) extends Query {

  override def createParameterList(): ParameterList = {
    val subparams = new Array[SimpleParameterList](subqueries.length)
    var i = 0
    while (i < subqueries.length) {
      subparams(i) =
        subqueries(i).createParameterList().asInstanceOf[SimpleParameterList]
      i += 1
    }
    new CompositeParameterList(subparams, offsets)
  }

  override def toString(parameters: ParameterList | Null): String =
    toString(parameters, DefaultSqlSerializationContext.STDSTR_IDEMPOTENT)

  override def toString(
      parameters: ParameterList | Null,
      context: SqlSerializationContext
  ): String = {
    val subparams: Array[SimpleParameterList] | Null =
      if (parameters == null) null
      else parameters.asInstanceOf[V3ParameterList].getSubparams()

    val sbuf = new StringBuilder(
      subqueries(0)
        .toString(if (subparams == null) null else subparams(0), context)
    )
    var i = 1
    while (i < subqueries.length) {
      sbuf.append(';')
      sbuf.append(
        subqueries(i)
          .toString(if (subparams == null) null else subparams(i), context)
      )
      i += 1
    }
    sbuf.toString()
  }

  override def getNativeSql(): String = {
    val sbuf = new StringBuilder(subqueries(0).getNativeSql())
    var i = 1
    while (i < subqueries.length) {
      sbuf.append(';')
      sbuf.append(subqueries(i).getNativeSql())
      i += 1
    }
    sbuf.toString()
  }

  override def getSqlCommand(): SqlCommand | Null = null

  override def toString(): String = toString(null)

  override def close(): Unit = {
    for (subquery <- subqueries) {
      subquery.close()
    }
  }

  override def getSubqueries(): Array[Query] =
    subqueries.asInstanceOf[Array[Query]]

  override def isStatementDescribed(): Boolean = {
    var i = 0
    while (i < subqueries.length) {
      val subquery = subqueries(i)
      if (!subquery.isStatementDescribed()) {
        return false
      }
      i += 1
    }
    true
  }

  override def isEmpty(): Boolean = {
    var i = 0
    while (i < subqueries.length) {
      val subquery = subqueries(i)
      if (!subquery.isEmpty()) {
        return false
      }
      i += 1
    }
    true
  }

  override def getBatchSize(): Int = 0 // no-op, unsupported

  override def getResultSetColumnNameIndexMap(): JMap[String, Integer] | Null =
    null // unsupported
}
