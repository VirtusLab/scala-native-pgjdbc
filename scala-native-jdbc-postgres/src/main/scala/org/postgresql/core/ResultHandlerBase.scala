/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.util.internal.Nullness.castNonNull

import java.sql.{SQLException, SQLWarning}
import java.util.List as JList

/** Empty implementation of [[ResultHandler]] interface.
  * `SQLException#setNextException(SQLException)` has `O(N)` complexity, so
  * this class tracks the last exception object to speedup `setNextException`.
  */
class ResultHandlerBase extends ResultHandler {
  // Last exception is tracked to avoid O(N) SQLException#setNextException just in case there
  // will be lots of exceptions (e.g. all batch rows fail with constraint violation or so)
  private var firstException: SQLException | Null = null
  private var lastException: SQLException | Null = null

  private var firstWarning: SQLWarning | Null = null
  private var lastWarning: SQLWarning | Null = null

  override def handleResultRows(
      fromQuery: Query,
      fields: Array[Field],
      tuples: JList[Tuple],
      cursor: ResultCursor | Null
  ): Unit = {}

  override def handleCommandStatus(
      status: String,
      updateCount: Long,
      insertOID: Long
  ): Unit = {}

  override def secureProgress(): Unit = {}

  override def handleWarning(warning: SQLWarning): Unit = {
    if (firstWarning == null) {
      firstWarning = warning
      lastWarning = warning
    } else {
      val lastWarning: SQLWarning = castNonNull(this.lastWarning).nn
      lastWarning.setNextException(warning)
      this.lastWarning = warning
    }
  }

  override def handleError(error: SQLException): Unit = {
    if (firstException == null) {
      firstException = error
      lastException = error
    } else {
      castNonNull(lastException).nn.setNextException(error)
      this.lastException = error
    }
  }

  @throws[SQLException]
  override def handleCompletion(): Unit = {
    val firstException = this.firstException
    if (firstException != null) {
      throw firstException
    }
  }

  override def getException(): SQLException | Null = firstException

  override def getWarning(): SQLWarning | Null = firstWarning
}
