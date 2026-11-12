/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import java.sql.{SQLException, SQLWarning}
import java.util.{List as JList}

trait ResultHandler {
  def handleResultRows(
      fromQuery: Query,
      fields: Array[Field],
      tuples: JList[Tuple],
      cursor: ResultCursor | Null
  ): Unit
  def handleCommandStatus(
      status: String,
      updateCount: Long,
      insertOID: Long
  ): Unit
  def handleWarning(warning: SQLWarning): Unit
  def handleError(error: SQLException): Unit
  @throws[SQLException]
  def handleCompletion(): Unit
  def secureProgress(): Unit
  def getException(): SQLException | Null
  def getWarning(): SQLWarning | Null
}
