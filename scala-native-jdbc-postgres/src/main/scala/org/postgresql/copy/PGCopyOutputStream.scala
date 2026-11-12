/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.copy

import org.postgresql.PGConnection
import org.postgresql.util.ByteStreamWriter
import org.postgresql.util.GT

import java.io.IOException
import java.io.OutputStream
import java.sql.SQLException

/** OutputStream for buffered input into a PostgreSQL COPY FROM STDIN operation.
  */
class PGCopyOutputStream extends OutputStream with CopyIn {
  private var op: CopyIn | Null = null
  private var copyBuffer: Array[Byte] = null.asInstanceOf[Array[Byte]]
  private val singleByteBuffer: Array[Byte] = new Array[Byte](1)
  private var at: Int = 0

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
  def this(connection: PGConnection, sql: String) = {
    this()
    this.op = connection.getCopyAPI().copyIn(sql)
    this.copyBuffer = new Array[Byte](CopyManager.DEFAULT_BUFFER_SIZE)
  }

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
  def this(connection: PGConnection, sql: String, bufferSize: Int) = {
    this()
    this.op = connection.getCopyAPI().copyIn(sql)
    this.copyBuffer = new Array[Byte](bufferSize)
  }

  /** Use given CopyIn operation for writing.
    *
    * @param op
    *   COPY FROM STDIN operation
    */
  def this(op: CopyIn) = {
    this()
    this.op = op
    this.copyBuffer = new Array[Byte](CopyManager.DEFAULT_BUFFER_SIZE)
  }

  /** Use given CopyIn operation for writing.
    *
    * @param op
    *   COPY FROM STDIN operation
    * @param bufferSize
    *   try to send this many bytes at a time
    */
  def this(op: CopyIn, bufferSize: Int) = {
    this()
    this.op = op
    this.copyBuffer = new Array[Byte](bufferSize)
  }

  private def getOp(): CopyIn = op.nn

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
    val currentOp = this.op
    if (currentOp == null) {
      return
    }

    if (currentOp.isActive()) {
      try {
        endCopy()
      } catch {
        case se: SQLException =>
          throw new IOException("Ending write to copy failed.", se)
      }
    }
    this.op = null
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
    if (at > 0 && siz > copyBuffer.length - at) {
      // would not fit into rest of our buf, so flush buf
      getOp().writeToCopy(copyBuffer, 0, at)
      at = 0
    }
    if (siz > copyBuffer.length) {
      // would still not fit into buf, so just pass it through
      getOp().writeToCopy(buf, off, siz)
    } else {
      // fits into our buf, so save it there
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
    op != null && op.nn.isActive()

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
