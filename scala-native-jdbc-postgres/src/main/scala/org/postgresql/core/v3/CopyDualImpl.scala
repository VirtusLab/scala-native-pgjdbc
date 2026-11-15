/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core.v3

import org.postgresql.copy.CopyDual
import org.postgresql.util.{ByteStreamWriter, PSQLException}

import java.sql.SQLException
import java.util.ArrayDeque

class CopyDualImpl extends CopyOperationImpl with CopyDual {
  private val received = new ArrayDeque[Array[Byte]]()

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

  @throws[SQLException]
  override def readFromCopy(): Array[Byte] | Null =
    readFromCopy(true)

  @throws[SQLException]
  override def readFromCopy(block: Boolean): Array[Byte] | Null = {
    if (received.isEmpty()) {
      getQueryExecutor().readFromCopy(this, block)
    }
    received.poll()
  }

  @throws[PSQLException]
  override def handleCommandStatus(status: String): Unit = {
    // no-op for dual copy
  }

  override protected[v3] def handleCopydata(data: Array[Byte]): Unit = {
    received.add(data)
  }
}
