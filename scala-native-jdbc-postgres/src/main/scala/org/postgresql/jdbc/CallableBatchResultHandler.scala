/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.core.Field
import org.postgresql.core.ParameterList
import org.postgresql.core.Query
import org.postgresql.core.ResultCursor
import org.postgresql.core.Tuple

import java.util.{List as JList}

private[jdbc] class CallableBatchResultHandler(
    statement: PgStatement,
    queries: Array[Query],
    parameterLists: Array[ParameterList | Null] | Null
) extends BatchResultHandler(statement, queries, parameterLists, false) {

  override def handleResultRows(
      fromQuery: Query,
      fields: Array[Field],
      tuples: JList[Tuple],
      cursor: ResultCursor | Null
  ): Unit = {
    /* ignore */
  }
}
