/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.sql

import java.sql.{Connection, SQLException}

trait PooledConnection {
  @throws[SQLException]
  def getConnection(): Connection

  @throws[SQLException]
  def close(): Unit

  def addConnectionEventListener(listener: ConnectionEventListener): Unit
  def removeConnectionEventListener(listener: ConnectionEventListener): Unit
  def addStatementEventListener(listener: StatementEventListener): Unit
  def removeStatementEventListener(listener: StatementEventListener): Unit
}
