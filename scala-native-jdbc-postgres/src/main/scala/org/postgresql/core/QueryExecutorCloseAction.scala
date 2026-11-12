/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import java.io.{Closeable, IOException}
import java.util.concurrent.atomic.AtomicReferenceFieldUpdater
import java.util.logging.{Level, Logger}

/** The action performs connection cleanup, so it is properly terminated from
  * the backend point of view.
  *
  * Since PGStream is a stub in this libpq-backed driver, this class is
  * simplified to just track closed state.
  */
class QueryExecutorCloseAction(private var pgStream: PGStream | Null)
    extends Closeable {
  private val LOGGER = Logger.getLogger(classOf[QueryExecutorBase].getName)

  @volatile private var closed = false

  def isClosed(): Boolean = {
    closed || (pgStream != null && pgStream.nn.isClosed())
  }

  def abort(): Unit = {
    if (closed) return
    closed = true
    val stream = pgStream
    pgStream = null
    if (stream != null) {
      try {
        LOGGER.log(Level.FINEST, " FE=> close socket")
        stream.close()
      } catch {
        case _: IOException => // ignore
      }
    }
  }

  @throws[IOException]
  override def close(): Unit = {
    LOGGER.log(Level.FINEST, " FE=> Terminate")
    if (closed) return
    closed = true
    val stream = pgStream
    pgStream = null
    if (stream != null) {
      // In the libpq-backed driver, PGStream.close() delegates to PQfinish,
      // which sends the Terminate message and shuts down the socket. We
      // deliberately skip the raw `sendChar('X')` wire protocol path the
      // original pgjdbc used — those PGStream methods are stubs here.
      try stream.close()
      catch { case _: IOException => /* ignore */ }
    }
  }
}
