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
import org.postgresql.util.internal.Nullness.castNonNull
import org.postgresql.util.GT
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

import java.io.IOException
import java.io.InputStream
import java.sql.SQLException
import java.util.Arrays

// Scala Native: Java has no no-arg constructor; the Scala primary constructor is private so that
// the two public auxiliary constructors below keep pgjdbc's signatures and parameter names (a
// public primary `(op: CopyOut)` would clash with the private `op` field). The `(op)` constructor
// is declared first because Scala auxiliary constructors may only call earlier-defined ones.
/** InputStream for reading from a PostgreSQL COPY TO STDOUT operation.
  */
class PGCopyInputStream private () extends InputStream with CopyOut {
  private var op: CopyOut | Null = null
  private var buf: Array[Byte] | Null = null
  private var at: Int = 0
  private var len: Int = 0

  /** Use given CopyOut operation for reading.
    *
    * @param op
    *   COPY TO STDOUT operation
    */
  def this(op: CopyOut) = {
    this()
    this.op = op
  }

  /** Uses given connection for specified COPY TO STDOUT operation.
    *
    * @param connection
    *   database connection to use for copying (protocol version 3 required)
    * @param sql
    *   COPY TO STDOUT statement
    * @throws SQLException
    *   if initializing the operation fails
    */
  @throws[SQLException]
  def this(connection: PGConnection, sql: String) =
    this(connection.getCopyAPI().copyOut(sql))

  private def getOp(): CopyOut =
    castNonNull(op)

  @throws[IOException]
  private def fillBuffer(): Array[Byte] | Null = {
    if (at >= len) {
      try {
        buf = getOp().readFromCopy()
      } catch {
        case sqle: SQLException =>
          throw new IOException(
            GT.tr("Copying from database failed: {0}", sqle.getMessage()),
            sqle
          )
      }
      if (buf == null) {
        at = -1
      } else {
        at = 0
        len = buf.nn.length
      }
    }
    buf
  }

  @throws[IOException]
  private def checkClosed(): Unit = {
    if (op == null) {
      throw new IOException(GT.tr("This copy stream is closed."))
    }
  }

  @throws[IOException]
  override def available(): Int = {
    checkClosed()
    if (buf != null) len - at else 0
  }

  @throws[IOException]
  override def read(): Int = {
    checkClosed()
    val data = fillBuffer()
    if (data != null) {
      val b = data.nn(at) & 0xff
      at += 1
      b
    } else -1
  }

  @throws[IOException]
  override def read(buf: Array[Byte]): Int =
    read(buf, 0, buf.length)

  @throws[IOException]
  override def read(buf: Array[Byte], off: Int, siz: Int): Int = {
    checkClosed()
    var got = 0
    var data = fillBuffer()
    while (got < siz && data != null) {
      val length = Math.min(siz - got, len - at)
      System.arraycopy(data.nn, at, buf, off + got, length)
      at += length
      got += length
      data = fillBuffer()
    }
    if (got == 0 && data == null) -1 else got
  }

  @throws[SQLException]
  override def readFromCopy(): Array[Byte] | Null = {
    var result: Array[Byte] | Null = null
    try {
      val data = fillBuffer()
      if (data != null) {
        if (at > 0 || len < data.nn.length) {
          result = Arrays.copyOfRange(data.nn, at, len)
        } else {
          result = data
        }
        // Mark the buffer as fully read
        at = len
      }
    } catch {
      case ioe: IOException =>
        throw new PSQLException(
          GT.tr("Read from copy failed."),
          PSQLState.CONNECTION_FAILURE,
          ioe
        )
    }
    result
  }

  @throws[SQLException]
  override def readFromCopy(block: Boolean): Array[Byte] | Null =
    readFromCopy()

  @throws[IOException]
  override def close(): Unit = {
    // Don't complain about a double close.
    val op = this.op
    if (op != null) {
      if (op.isActive()) {
        try {
          op.cancelCopy()
        } catch {
          case se: SQLException =>
            throw new IOException("Failed to close copy reader.", se)
        }
      }
      this.op = null
    }
  }

  @throws[SQLException]
  override def cancelCopy(): Unit =
    getOp().cancelCopy()

  override def getFormat(): Int =
    getOp().getFormat()

  override def getFieldFormat(field: Int): Int =
    getOp().getFieldFormat(field)

  override def getFieldCount(): Int =
    getOp().getFieldCount()

  override def isActive(): Boolean = {
    val op = this.op
    op != null && op.isActive()
  }

  override def getHandledRowCount(): Long =
    getOp().getHandledRowCount()
}
