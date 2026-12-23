/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.copy

import org.postgresql.core.BaseConnection
import org.postgresql.core.Encoding
import org.postgresql.core.QueryExecutor
import org.postgresql.util.ByteStreamWriter
import org.postgresql.util.GT
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.Reader
import java.io.Writer
import java.sql.SQLException

/** API for PostgreSQL COPY bulk data transfer.
  */
class CopyManager(connection: BaseConnection) {

  private val encoding: Encoding = connection.getEncoding()
  private val queryExecutor: QueryExecutor = connection.getQueryExecutor()

  @throws[SQLException]
  def copyIn(sql: String): CopyIn | Null = {
    val op: CopyOperation =
      queryExecutor.startCopy(sql, connection.getAutoCommit())
    if (op == null || op.isInstanceOf[CopyIn]) {
      op.asInstanceOf[CopyIn]
    } else {
      op.cancelCopy()
      throw new PSQLException(
        GT.tr("Requested CopyIn but got {0}", op.getClass().getName()),
        PSQLState.WRONG_OBJECT_TYPE
      )
    }
  }

  @throws[SQLException]
  def copyOut(sql: String): CopyOut | Null = {
    val op: CopyOperation =
      queryExecutor.startCopy(sql, connection.getAutoCommit())
    if (op == null || op.isInstanceOf[CopyOut]) {
      op.asInstanceOf[CopyOut]
    } else {
      op.cancelCopy()
      throw new PSQLException(
        GT.tr("Requested CopyOut but got {0}", op.getClass().getName()),
        PSQLState.WRONG_OBJECT_TYPE
      )
    }
  }

  @throws[SQLException]
  def copyDual(sql: String): CopyDual | Null = {
    val op: CopyOperation =
      queryExecutor.startCopy(sql, connection.getAutoCommit())
    if (op == null || op.isInstanceOf[CopyDual]) {
      op.asInstanceOf[CopyDual]
    } else {
      op.cancelCopy()
      throw new PSQLException(
        GT.tr("Requested CopyDual but got {0}", op.getClass().getName()),
        PSQLState.WRONG_OBJECT_TYPE
      )
    }
  }

  /** Pass results of a COPY TO STDOUT query from database into a Writer.
    *
    * @param sql
    *   COPY TO STDOUT statement
    * @param to
    *   the Writer to write the results to (row by row). The Writer is not
    *   closed at the end of the Copy Out operation.
    * @return
    *   number of rows updated for server 8.2 or newer; -1 for older
    * @throws SQLException
    *   on database usage errors
    * @throws IOException
    *   upon writer or database connection failure
    */
  @throws[SQLException]
  @throws[IOException]
  def copyOut(sql: String, to: Writer): Long = {
    var buf: Array[Byte] | Null = null
    val cp = copyOut(sql).nn
    try {
      buf = cp.readFromCopy()
      while (buf != null) {
        to.write(encoding.decode(buf.nn))
        buf = cp.readFromCopy()
      }
      cp.getHandledRowCount()
    } catch {
      case ioEX: IOException =>
        // if not handled this way the close call will hang, at least in 8.2
        if (cp.isActive()) {
          cp.cancelCopy()
        }
        try {
          // read until exhausted or operation cancelled SQLException
          buf = cp.readFromCopy()
          while (buf != null) {
            buf = cp.readFromCopy()
          }
        } catch {
          case _: SQLException => // typically after several kB
        }
        throw ioEX
    } finally {
      // see to it that we do not leave the connection locked
      if (cp.isActive()) {
        cp.cancelCopy()
      }
    }
  }

  /** Pass results of a COPY TO STDOUT query from database into an OutputStream.
    *
    * @param sql
    *   COPY TO STDOUT statement
    * @param to
    *   the stream to write the results to (row by row) The stream is not closed
    *   at the end of the operation. This is intentional so the caller can
    *   continue to write to the output stream
    * @return
    *   number of rows updated for server 8.2 or newer; -1 for older
    * @throws SQLException
    *   on database usage errors
    * @throws IOException
    *   upon output stream or database connection failure
    */
  @throws[SQLException]
  @throws[IOException]
  def copyOut(sql: String, to: OutputStream): Long = {
    var buf: Array[Byte] | Null = null
    val cp = copyOut(sql).nn
    try {
      buf = cp.readFromCopy()
      while (buf != null) {
        to.write(buf.nn)
        buf = cp.readFromCopy()
      }
      cp.getHandledRowCount()
    } catch {
      case ioEX: IOException =>
        // if not handled this way the close call will hang, at least in 8.2
        if (cp.isActive()) {
          cp.cancelCopy()
        }
        try {
          // read until exhausted or operation cancelled SQLException
          buf = cp.readFromCopy()
          while (buf != null) {
            buf = cp.readFromCopy()
          }
        } catch {
          case _: SQLException => // typically after several kB
        }
        throw ioEX
    } finally {
      // see to it that we do not leave the connection locked
      if (cp.isActive()) {
        cp.cancelCopy()
      }
    }
  }

  /** Use COPY FROM STDIN for very fast copying from a Reader into a database
    * table.
    *
    * @param sql
    *   COPY FROM STDIN statement
    * @param from
    *   a CSV file or such
    * @return
    *   number of rows updated for server 8.2 or newer; -1 for older
    * @throws SQLException
    *   on database usage issues
    * @throws IOException
    *   upon reader or database connection failure
    */
  @throws[SQLException]
  @throws[IOException]
  def copyIn(sql: String, from: Reader): Long =
    copyIn(sql, from, CopyManager.DEFAULT_BUFFER_SIZE)

  /** Use COPY FROM STDIN for very fast copying from a Reader into a database
    * table.
    *
    * @param sql
    *   COPY FROM STDIN statement
    * @param from
    *   a CSV file or such
    * @param bufferSize
    *   number of characters to buffer and push over network to server at once
    * @return
    *   number of rows updated for server 8.2 or newer; -1 for older
    * @throws SQLException
    *   on database usage issues
    * @throws IOException
    *   upon reader or database connection failure
    */
  @throws[SQLException]
  @throws[IOException]
  def copyIn(sql: String, from: Reader, bufferSize: Int): Long = {
    val cbuf = new Array[Char](bufferSize)
    var len = 0
    val cp = copyIn(sql).nn
    try {
      len = from.read(cbuf)
      while (len >= 0) {
        if (len > 0) {
          val buf = encoding.encode(new String(cbuf, 0, len))
          cp.writeToCopy(buf, 0, buf.length)
        }
        len = from.read(cbuf)
      }
      cp.endCopy()
    } finally {
      // see to it that we do not leave the connection locked
      if (cp.isActive()) {
        cp.cancelCopy()
      }
    }
  }

  /** Use COPY FROM STDIN for very fast copying from an InputStream into a
    * database table.
    *
    * @param sql
    *   COPY FROM STDIN statement
    * @param from
    *   a CSV file or such
    * @return
    *   number of rows updated for server 8.2 or newer; -1 for older
    * @throws SQLException
    *   on database usage issues
    * @throws IOException
    *   upon input stream or database connection failure
    */
  @throws[SQLException]
  @throws[IOException]
  def copyIn(sql: String, from: InputStream): Long =
    copyIn(sql, from, CopyManager.DEFAULT_BUFFER_SIZE)

  /** Use COPY FROM STDIN for very fast copying from an InputStream into a
    * database table.
    *
    * @param sql
    *   COPY FROM STDIN statement
    * @param from
    *   a CSV file or such
    * @param bufferSize
    *   number of bytes to buffer and push over network to server at once
    * @return
    *   number of rows updated for server 8.2 or newer; -1 for older
    * @throws SQLException
    *   on database usage issues
    * @throws IOException
    *   upon input stream or database connection failure
    */
  @throws[SQLException]
  @throws[IOException]
  def copyIn(sql: String, from: InputStream, bufferSize: Int): Long = {
    val buf = new Array[Byte](bufferSize)
    var len = 0
    val cp = copyIn(sql).nn
    try {
      len = from.read(buf)
      while (len >= 0) {
        if (len > 0) {
          cp.writeToCopy(buf, 0, len)
        }
        len = from.read(buf)
      }
      cp.endCopy()
    } finally {
      // see to it that we do not leave the connection locked
      if (cp.isActive()) {
        cp.cancelCopy()
      }
    }
  }

  /** Use COPY FROM STDIN for very fast copying from a ByteStreamWriter into a
    * database table.
    *
    * @param sql
    *   COPY FROM STDIN statement
    * @param from
    *   the source of bytes, e.g. a ByteBufferByteStreamWriter
    * @return
    *   number of rows updated for server 8.2 or newer; -1 for older
    * @throws SQLException
    *   on database usage issues
    * @throws IOException
    *   upon input stream or database connection failure
    */
  @throws[SQLException]
  @throws[IOException]
  def copyIn(sql: String, from: ByteStreamWriter): Long = {
    val cp = copyIn(sql).nn
    try {
      cp.writeToCopy(from)
      cp.endCopy()
    } finally {
      // see to it that we do not leave the connection locked
      if (cp.isActive()) {
        cp.cancelCopy()
      }
    }
  }
}

object CopyManager {
  // I don't know what the best buffer size is, so we let people specify it if
  // they want, and if they don't know, we don't make them guess, so that if we
  // do figure it out we can just set it here and they reap the rewards.
  // Note that this is currently being used for both a number of bytes and a number
  // of characters.
  private[copy] val DEFAULT_BUFFER_SIZE: Int = 65536
}
