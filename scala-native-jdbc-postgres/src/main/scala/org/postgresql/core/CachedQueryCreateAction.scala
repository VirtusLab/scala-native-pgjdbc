/*
 * Copyright (c) 2015, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import org.postgresql.jdbc.PreferQueryMode
import org.postgresql.util.LruCache

import java.sql.SQLException
import java.util.{List => JList}

class CachedQueryCreateAction(queryExecutor: QueryExecutor)
    extends LruCache.CreateAction[AnyRef, CachedQuery] {

  private val EMPTY_RETURNING = new Array[String](0)

  @throws[SQLException]
  override def create(key: AnyRef): CachedQuery = {
    assert(
      key.isInstanceOf[String] || key.isInstanceOf[BaseQueryKey],
      s"Query key should be String or BaseQueryKey. Given ${key.getClass}, sql: $key"
    )

    var queryKey: BaseQueryKey | Null = null
    var parsedSql: String = null.asInstanceOf[String]
    key match {
      case bqk: BaseQueryKey =>
        queryKey = bqk
        parsedSql = bqk.sql
      case s: String =>
        parsedSql = s
    }
    if (key.isInstanceOf[String] || queryKey.nn.escapeProcessing) {
      parsedSql = Parser.replaceProcessing(
        parsedSql,
        true,
        queryExecutor.getStandardConformingStrings()
      )
    }

    var isFunction = false
    key match {
      case _: CallableQueryKey =>
        val callInfo = Parser.modifyJdbcCall(
          parsedSql,
          queryExecutor.getStandardConformingStrings(),
          queryExecutor.getServerVersionNum(),
          queryExecutor.getEscapeSyntaxCallMode()
        )
        parsedSql = callInfo.getSql()
        isFunction = callInfo.isFunction()
      case _ =>
    }

    val isParameterized =
      key.isInstanceOf[String] || queryKey.nn.isParameterized
    val splitStatements = isParameterized ||
      queryExecutor
        .getPreferQueryMode()
        .compareTo(PreferQueryMode.EXTENDED) >= 0

    val returningColumns: Array[String] = key match {
      case qrk: QueryWithReturningColumnsKey => qrk.columnNames
      case _                                 => EMPTY_RETURNING
    }

    val queries: JList[NativeQuery] = Parser.parseJdbcSql(
      parsedSql,
      queryExecutor.getStandardConformingStrings(),
      isParameterized,
      splitStatements,
      queryExecutor.isReWriteBatchedInsertsEnabled(),
      queryExecutor.getQuoteReturningIdentifiers(),
      returningColumns*
    )

    val query = queryExecutor.wrap(queries)
    new CachedQuery(key, query, isFunction)
  }
}
