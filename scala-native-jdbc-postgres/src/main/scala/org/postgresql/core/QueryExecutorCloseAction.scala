/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import java.io.{Closeable, IOException}
import java.util.concurrent.atomic.AtomicReference
import java.util.logging.{Level, Logger}

/** The action performs connection cleanup, so it is properly terminated from
  * the backend point of view. Implementation note: it should keep only the
  * minimum number of object references to reduce heap usage in case the user
  * abandons connection without closing it first.
  */
class QueryExecutorCloseAction(pgStream0: PGStream) extends Closeable {
  import QueryExecutorCloseAction.LOGGER

  // pgjdbc uses a `volatile @Nullable PGStream pgStream` field driven by an
  // AtomicReferenceFieldUpdater (PG_STREAM_UPDATER). Scala Native's javalib
  // provides no AtomicReferenceFieldUpdater.newUpdater (no field reflection),
  // so the same volatile-read + compareAndSet semantics are expressed with an
  // AtomicReference holding the stream.
  private val pgStream: AtomicReference[PGStream | Null] =
    new AtomicReference[PGStream | Null](pgStream0)

  def isClosed(): Boolean = {
    val pgStream = this.pgStream.get()
    pgStream == null || pgStream.nn.isClosed()
  }

  def abort(): Unit = {
    val pgStream = this.pgStream.get()
    if (pgStream == null || !this.pgStream.compareAndSet(pgStream, null)) {
      // The connection has already been closed
      ()
    } else {
      try {
        LOGGER.log(Level.FINEST, " FE=> close socket")
        pgStream.nn.getSocket().close()
      } catch {
        case _: IOException =>
        // ignore
      }
    }
  }

  @throws[IOException]
  override def close(): Unit = {
    LOGGER.log(Level.FINEST, " FE=> Terminate")
    val pgStream = this.pgStream.get()
    if (pgStream == null || !this.pgStream.compareAndSet(pgStream, null)) {
      // The connection has already been closed
      ()
    } else {
      val stream: PGStream = pgStream.nn
      sendCloseMessage(stream)

      // Technically speaking, this check should not be needed,
      // however org.postgresql.test.jdbc2.ConnectionTest.testPGStreamSettings
      // closes pgStream reflectively, so here's an extra check to prevent failures
      // when getNetworkTimeout is called on a closed stream
      if (!stream.isClosed()) {
        stream.flush()
        stream.close()
      }
    }
  }

  @throws[IOException]
  def sendCloseMessage(pgStream: PGStream): Unit = {
    // Technically speaking, this check should not be needed,
    // however org.postgresql.test.jdbc2.ConnectionTest.testPGStreamSettings
    // closes pgStream reflectively, so here's an extra check to prevent failures
    // when getNetworkTimeout is called on a closed stream
    if (!pgStream.isClosed()) {
      // Prevent blocking the thread for too long
      // The connection will be discarded anyway, so there's no much sense in waiting long
      val timeout = pgStream.getNetworkTimeout()
      if (timeout == 0 || timeout > 1000) {
        pgStream.setNetworkTimeout(1000)
      }
      pgStream.sendChar(PgMessageType.TERMINATE_REQUEST)
      pgStream.sendInteger4(4)
    }
  }
}

object QueryExecutorCloseAction {
  private val LOGGER: Logger =
    Logger.getLogger(classOf[QueryExecutorBase].getName)
}
