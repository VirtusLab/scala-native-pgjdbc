/*
 * Copyright (c) 2015, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3

/** Information for "pending describe queue".
  *
  * @see
  *   QueryExecutorImpl#pendingDescribeStatementQueue
  */
private[v3] class DescribeRequest private[v3] (
    val query: SimpleQuery,
    val parameterList: SimpleParameterList,
    val describeOnly: Boolean,
    val statementName: String | Null
)
