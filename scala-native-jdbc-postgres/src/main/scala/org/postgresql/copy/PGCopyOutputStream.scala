/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.copy

import org.postgresql.PGConnection
import org.postgresql.util.ByteStreamWriter
import org.postgresql.util.GT
import org.postgresql.util.internal.Nullness.castNonNull

import java.io.IOException
import java.io.OutputStream
import java.sql.SQLException

// Scala Native: Java has no constructor taking only the buffer; the Scala primary constructor is
// private and only creates the final `copyBuffer`, so that the four public auxiliary constructors
// below keep pgjdbc's signatures and parameter names (a public primary `(op: CopyIn, bufferSize:
// Int)` would clash with the private `op` field). The `(op, bufferSize)` and `(op)` constructors
// are declared first because Scala auxiliary constructors may only call earlier-defined ones.
/** OutputStream for buffered input into a PostgreSQL COPY FROM STDIN operation.
  */
class PGCopyOutputStream private (private val copyBuffer: Array[Byte])
    extends OutputStream
    with CopyIn {
  private var op: CopyIn | Null = null
  private val singleByteBuffer: Array[Byte] = new Array[Byte](1)
  private var at: Int = 0

  /** Use given CopyIn operation for writing.
    *
    * @param op
    *   COPY FROM STDIN operation
    * @param bufferSize
    *   try to send this many bytes at a time
    */
  def this(op: CopyIn, bufferSize: Int) = {
    this(new Array[Byte](bufferSize))
    this.op = op
  }

  /** Use given CopyIn operation for writing.
    *
    * @param op
    *   COPY FROM STDIN operation
    */
  def this(op: CopyIn) =
    this(op, CopyManager.DEFAULT_BUFFER_SIZE)

  /** Uses given connection for specified COPY FROM STDIN operation.
    *
    * @param connection
    *   database connection to use for copying (protocol version 3 required)
    * @param sql
    *   COPY FROM STDIN statement
    * @param bufferSize
    *   try to send this many bytes at a time
    * @throws SQLException
    *   if initializing the operation fails
    */
  @throws[SQLException]
  def this(connection: PGConnection, sql: String, bufferSize: Int) =
    this(connection.getCopyAPI().copyIn(sql), bufferSize)

  /** Uses given connection for specified COPY FROM STDIN operation.
    *
    * @param connection
    *   database connection to use for copying (protocol version 3 required)
    * @param sql
    *   COPY FROM STDIN statement
    * @throws SQLException
    *   if initializing the operation fails
    */
  @throws[SQLException]
  def this(connection: PGConnection, sql: String) =
    this(connection, sql, CopyManager.DEFAULT_BUFFER_SIZE)

  private def getOp(): CopyIn =
    castNonNull(op)

  @throws[IOException]
  override def write(b: Int): Unit = {
    checkClosed()
    if (b < 0 || b > 255) {
      throw new IOException(
        GT.tr(
          "Cannot write to copy a byte of value {0}",
          b.asInstanceOf[AnyRef]
        )
      )
    }
    singleByteBuffer(0) = b.toByte
    write(singleByteBuffer, 0, 1)
  }

  @throws[IOException]
  override def write(buf: Array[Byte]): Unit =
    write(buf, 0, buf.length)

  @throws[IOException]
  override def write(buf: Array[Byte], off: Int, siz: Int): Unit = {
    checkClosed()
    try {
      writeToCopy(buf, off, siz)
    } catch {
      case se: SQLException =>
        throw new IOException("Write to copy failed.", se)
    }
  }

  @throws[IOException]
  private def checkClosed(): Unit = {
    if (op == null) {
      throw new IOException(GT.tr("This copy stream is closed."))
    }
  }

  @throws[IOException]
  override def close(): Unit = {
    // Don't complain about a double close.
    val op = this.op
    if (op != null) {
      if (op.isActive()) {
        try {
          endCopy()
        } catch {
          case se: SQLException =>
            throw new IOException("Ending write to copy failed.", se)
        }
      }
      this.op = null
    }
  }

  @throws[IOException]
  override def flush(): Unit = {
    checkClosed()
    try {
      getOp().writeToCopy(copyBuffer, 0, at)
      at = 0
      getOp().flushCopy()
    } catch {
      case e: SQLException =>
        throw new IOException("Unable to flush stream", e)
    }
  }

  @throws[SQLException]
  override def writeToCopy(buf: Array[Byte], off: Int, siz: Int): Unit = {
    if (at > 0
        && siz > copyBuffer.length - at) { // would not fit into rest of our buf, so flush buf
      getOp().writeToCopy(copyBuffer, 0, at)
      at = 0
    }
    if (siz > copyBuffer.length) { // would still not fit into buf, so just pass it through
      getOp().writeToCopy(buf, off, siz)
    } else { // fits into our buf, so save it there
      System.arraycopy(buf, off, copyBuffer, at, siz)
      at += siz
    }
  }

  @throws[SQLException]
  override def writeToCopy(from: ByteStreamWriter): Unit = {
    if (at > 0) {
      // flush existing buffer so order is preserved
      getOp().writeToCopy(copyBuffer, 0, at)
      at = 0
    }
    getOp().writeToCopy(from)
  }

  override def getFormat(): Int =
    getOp().getFormat()

  override def getFieldFormat(field: Int): Int =
    getOp().getFieldFormat(field)

  @throws[SQLException]
  override def cancelCopy(): Unit =
    getOp().cancelCopy()

  override def getFieldCount(): Int =
    getOp().getFieldCount()

  override def isActive(): Boolean =
    op != null && getOp().isActive()

  @throws[SQLException]
  override def flushCopy(): Unit =
    getOp().flushCopy()

  @throws[SQLException]
  override def endCopy(): Long = {
    if (at > 0) {
      getOp().writeToCopy(copyBuffer, 0, at)
    }
    getOp().endCopy()
    getHandledRowCount()
  }

  override def getHandledRowCount(): Long =
    getOp().getHandledRowCount()
}
