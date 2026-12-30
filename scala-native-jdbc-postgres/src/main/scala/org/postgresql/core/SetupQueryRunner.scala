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

import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.sql.{SQLException, SQLWarning}
import java.util.List as JList

/** Poor man's Statement & ResultSet, used for initial queries while we're still
  * initializing the system.
  */
object SetupQueryRunner {

  private class SimpleResultHandler extends ResultHandlerBase {
    private var tuples: JList[Tuple] | Null = null

    def getResults(): JList[Tuple] | Null = tuples

    override def handleResultRows(
        fromQuery: Query,
        fields: Array[Field],
        tuples: JList[Tuple],
        cursor: ResultCursor | Null
    ): Unit = {
      this.tuples = tuples
    }

    override def handleWarning(warning: SQLWarning): Unit = {
      // We ignore warnings. We assume we know what we're doing in the setup queries.
    }
  }

  @throws[SQLException]
  def run(
      executor: QueryExecutor,
      queryString: String,
      wantResults: Boolean
  ): Tuple | Null = {
    val query = executor.createSimpleQuery(queryString)
    val handler = new SimpleResultHandler()

    var flags =
      QueryExecutor.QUERY_ONESHOT | QueryExecutor.QUERY_SUPPRESS_BEGIN |
        QueryExecutor.QUERY_EXECUTE_AS_SIMPLE
    if (!wantResults) {
      flags |= QueryExecutor.QUERY_NO_RESULTS | QueryExecutor.QUERY_NO_METADATA
    }

    try {
      executor.execute(query, null, handler, 0, 0, flags)
    } finally {
      query.close()
    }

    if (!wantResults) {
      return null
    }

    val tuples = handler.getResults()
    if (tuples == null || tuples.size() != 1) {
      throw new PSQLException(
        GT.tr("An unexpected result was returned by a query."),
        PSQLState.CONNECTION_UNABLE_TO_CONNECT
      )
    }

    tuples.get(0)
  }
}
