/*
 * Copyright (c) 2015, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core.v3

/** Information for "pending execute queue".
  *
  * @see
  *   QueryExecutorImpl#pendingExecuteQueue
  */
class ExecuteRequest(
    val query: SimpleQuery,
    val portal: Portal | Null,
    val asSimple: Boolean
)
