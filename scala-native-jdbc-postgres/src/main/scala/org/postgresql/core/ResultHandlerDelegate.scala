/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import java.sql.{SQLException, SQLWarning}
import java.util.{List => JList}

class ResultHandlerDelegate(private val delegate: ResultHandler | Null)
    extends ResultHandler {

  override def handleResultRows(
      fromQuery: Query,
      fields: Array[Field],
      tuples: JList[Tuple],
      cursor: ResultCursor | Null
  ): Unit = {
    if (delegate != null)
      delegate.nn.handleResultRows(fromQuery, fields, tuples, cursor)
  }

  override def handleCommandStatus(
      status: String,
      updateCount: Long,
      insertOID: Long
  ): Unit = {
    if (delegate != null)
      delegate.nn.handleCommandStatus(status, updateCount, insertOID)
  }

  override def handleWarning(warning: SQLWarning): Unit = {
    if (delegate != null) delegate.nn.handleWarning(warning)
  }

  override def handleError(error: SQLException): Unit = {
    if (delegate != null) delegate.nn.handleError(error)
  }

  @throws[SQLException]
  override def handleCompletion(): Unit = {
    if (delegate != null) delegate.nn.handleCompletion()
  }

  override def secureProgress(): Unit = {
    if (delegate != null) delegate.nn.secureProgress()
  }

  override def getException(): SQLException | Null = {
    if (delegate != null) delegate.nn.getException()
    else null
  }

  override def getWarning(): SQLWarning | Null = {
    if (delegate != null) delegate.nn.getWarning()
    else null
  }
}
