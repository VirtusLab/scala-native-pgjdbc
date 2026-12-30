/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.sql

import java.sql.SQLException
import java.util.EventObject

class ConnectionEvent(source: PooledConnection) extends EventObject(source) {
  private var ex: SQLException | Null = null

  def this(source: PooledConnection, ex: SQLException) = {
    this(source)
    this.ex = ex
  }

  def getSQLException(): SQLException | Null = ex
}
