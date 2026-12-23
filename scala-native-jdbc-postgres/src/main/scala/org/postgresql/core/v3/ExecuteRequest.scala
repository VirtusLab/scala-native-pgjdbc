/*
 * Copyright (c) 2015, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3

/** Information for "pending execute queue".
  *
  * @see
  *   QueryExecutorImpl#pendingExecuteQueue
  */
private[v3] class ExecuteRequest(
    val query: SimpleQuery,
    val portal: Portal | Null,
    val asSimple: Boolean
)
