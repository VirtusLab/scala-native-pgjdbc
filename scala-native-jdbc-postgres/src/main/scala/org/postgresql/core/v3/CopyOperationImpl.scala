/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core.v3

import org.postgresql.copy.CopyOperation
import org.postgresql.util.{GT, PSQLException, PSQLState}
import org.postgresql.util.internal.Nullness.castNonNull

import java.sql.SQLException

abstract class CopyOperationImpl extends CopyOperation {
  private[v3] var queryExecutor: QueryExecutorImpl | Null = null
  private[v3] var rowFormat: Int = 0
  private[v3] var fieldFormats: Array[Int] | Null = null
  var handledRowCount: Long = -1

  private[v3] def init(
      q: QueryExecutorImpl,
      fmt: Int,
      fmts: Array[Int]
  ): Unit = {
    queryExecutor = q
    rowFormat = fmt
    fieldFormats = fmts
  }

  protected def getQueryExecutor(): QueryExecutorImpl =
    castNonNull(queryExecutor)

  @throws[SQLException]
  override def cancelCopy(): Unit =
    castNonNull(queryExecutor).cancelCopy(this)

  override def getFieldCount(): Int =
    castNonNull(fieldFormats).length

  override def getFieldFormat(field: Int): Int =
    castNonNull(fieldFormats)(field)

  override def getFormat(): Int = rowFormat

  override def isActive(): Boolean =
    castNonNull(queryExecutor).hasLockOn(this)

  @throws[PSQLException]
  def handleCommandStatus(status: String): Unit = {
    if (status.startsWith("COPY")) {
      val i = status.lastIndexOf(' ')
      handledRowCount =
        if (i > 3) java.lang.Long.parseLong(status.substring(i + 1)) else -1
    } else {
      throw new PSQLException(
        GT.tr("CommandComplete expected COPY but got: " + status),
        PSQLState.COMMUNICATION_ERROR
      )
    }
  }

  /** Consume received copy data.
    */
  @throws[PSQLException]
  protected[v3] def handleCopydata(data: Array[Byte]): Unit

  override def getHandledRowCount(): Long = handledRowCount
}
