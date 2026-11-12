/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core.v3

import org.postgresql.copy.CopyOut

import java.sql.SQLException

class CopyOutImpl extends CopyOperationImpl with CopyOut {
  private var currentDataRow: Array[Byte] | Null = null

  @throws[SQLException]
  override def readFromCopy(): Array[Byte] | Null =
    readFromCopy(true)

  @throws[SQLException]
  override def readFromCopy(block: Boolean): Array[Byte] | Null = {
    currentDataRow = null
    getQueryExecutor().readFromCopy(this, block)
    currentDataRow
  }

  override protected def handleCopydata(data: Array[Byte]): Unit = {
    currentDataRow = data
  }

  /** Package-private entry point used by QueryExecutorImpl when libpq delivers
    * copy data.
    */
  private[v3] def acceptCopyData(data: Array[Byte]): Unit = handleCopydata(data)
}
