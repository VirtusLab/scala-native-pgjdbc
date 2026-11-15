/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core.v3

import org.postgresql.copy.CopyIn
import org.postgresql.util.{ByteStreamWriter, GT, PSQLException, PSQLState}

import java.sql.SQLException

class CopyInImpl extends CopyOperationImpl with CopyIn {
  @throws[SQLException]
  override def writeToCopy(data: Array[Byte], off: Int, siz: Int): Unit =
    getQueryExecutor().writeToCopy(this, data, off, siz)

  @throws[SQLException]
  override def writeToCopy(from: ByteStreamWriter): Unit =
    getQueryExecutor().writeToCopy(this, from)

  @throws[SQLException]
  override def flushCopy(): Unit =
    getQueryExecutor().flushCopy(this)

  @throws[SQLException]
  override def endCopy(): Long =
    getQueryExecutor().endCopy(this)

  @throws[PSQLException]
  override protected[v3] def handleCopydata(data: Array[Byte]): Unit =
    throw new PSQLException(
      GT.tr("CopyIn copy direction can't receive data"),
      PSQLState.PROTOCOL_VIOLATION
    )
}
