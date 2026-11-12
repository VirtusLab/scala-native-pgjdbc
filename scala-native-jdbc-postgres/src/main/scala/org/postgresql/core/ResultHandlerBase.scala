/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import java.sql.{SQLException, SQLWarning}
import java.util.{List => JList}

class ResultHandlerBase extends ResultHandler {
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
      return
    }
    lastWarning.nn.setNextException(warning)
    lastWarning = warning
  }

  override def handleError(error: SQLException): Unit = {
    if (firstException == null) {
      firstException = error
      lastException = error
      return
    }
    lastException.nn.setNextException(error)
    lastException = error
  }

  @throws[SQLException]
  override def handleCompletion(): Unit = {
    val ex = firstException
    if (ex != null) throw ex
  }

  override def getException(): SQLException | Null = firstException

  override def getWarning(): SQLWarning | Null = firstWarning
}
