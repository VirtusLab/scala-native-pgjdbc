/*
 * Copyright (c) 2015, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.util.internal.Nullness.castNonNull

import org.postgresql.jdbc.PreferQueryMode
import org.postgresql.util.LruCache

import java.sql.SQLException
import java.util.List

/** Creates an instance of [[CachedQuery]] for a given connection.
  */
private[core] class CachedQueryCreateAction private[core] (
    private val queryExecutor: QueryExecutor
) extends LruCache.CreateAction[Object, CachedQuery] {

  @throws[SQLException]
  override def create(key: Object): CachedQuery = {
    // Java: assert key instanceof String || key instanceof BaseQueryKey : "Query key should be
    // String or BaseQueryKey. Given " + key.getClass() + ", sql: " + key;
    // Java assertions are disabled by default (no -ea); Scala's assert is always on, so it is omitted.
    var queryKey: BaseQueryKey = null
    var parsedSql: String = null
    if (key.isInstanceOf[BaseQueryKey]) {
      queryKey = key.asInstanceOf[BaseQueryKey]
      parsedSql = queryKey.sql
    } else {
      queryKey = null
      parsedSql = key.asInstanceOf[String]
    }
    if (key.isInstanceOf[String] || castNonNull(queryKey).escapeProcessing) {
      parsedSql = Parser.replaceProcessing(
        parsedSql,
        true,
        queryExecutor.getStandardConformingStrings()
      )
    }
    val isFunction: Boolean =
      if (key.isInstanceOf[CallableQueryKey]) {
        val callInfo: JdbcCallParseInfo = Parser.modifyJdbcCall(
          parsedSql,
          queryExecutor.getStandardConformingStrings(),
          queryExecutor.getServerVersionNum(),
          queryExecutor.getEscapeSyntaxCallMode()
        )
        parsedSql = callInfo.getSql()
        callInfo.isFunction()
      } else {
        false
      }
    val isParameterized: Boolean =
      key.isInstanceOf[String] || castNonNull(queryKey).isParameterized
    val splitStatements: Boolean = isParameterized || queryExecutor
      .getPreferQueryMode()
      .compareTo(PreferQueryMode.EXTENDED) >= 0

    val returningColumns: Array[String] =
      if (key.isInstanceOf[QueryWithReturningColumnsKey]) {
        key.asInstanceOf[QueryWithReturningColumnsKey].columnNames
      } else {
        CachedQueryCreateAction.EMPTY_RETURNING
      }

    val queries: List[NativeQuery] = Parser.parseJdbcSql(
      parsedSql,
      queryExecutor.getStandardConformingStrings(),
      isParameterized,
      splitStatements,
      queryExecutor.isReWriteBatchedInsertsEnabled(),
      queryExecutor.getQuoteReturningIdentifiers(),
      returningColumns*
    )

    val query: Query = queryExecutor.wrap(queries)
    new CachedQuery(key, query, isFunction)
  }
}

private[core] object CachedQueryCreateAction {
  private val EMPTY_RETURNING: Array[String] = new Array[String](0)
}
