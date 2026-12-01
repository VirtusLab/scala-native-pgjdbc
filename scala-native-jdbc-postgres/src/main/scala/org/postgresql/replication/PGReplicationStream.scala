/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication

import org.postgresql.replication.fluent.logical.LogicalReplicationOptions

import java.nio.ByteBuffer
import java.sql.SQLException

/** Not thread safe replication stream (though certain methods can be safely
  * called by different threads). After complete streaming should be closed, to
  * free resources on backend.
  */
trait PGReplicationStream extends AutoCloseable {

  /** Read next WAL record from backend. This method can block until a new
    * message is received from the server.
    */
  @throws[SQLException]
  def read(): ByteBuffer | Null

  /** Read next WAL record from backend. This method does not block. If no
    * message from backend is available, returns null.
    */
  @throws[SQLException]
  def readPending(): ByteBuffer | Null

  /** Parameter updates by execute read() method.
    *
    * It is safe to call this method in a thread different than the main thread.
    */
  def getLastReceiveLSN(): LogSequenceNumber

  /** Last flushed LSN sent in update message to backend.
    *
    * It is safe to call this method in a thread different than the main thread.
    */
  def getLastFlushedLSN(): LogSequenceNumber

  /** Last applied LSN sent in update message to backend.
    *
    * It is safe to call this method in a thread different than the main thread.
    */
  def getLastAppliedLSN(): LogSequenceNumber

  /** Set flushed LSN. This parameter will be sent to backend on next update
    * status iteration.
    *
    * It is safe to call this method in a thread different than the main thread.
    */
  def setFlushedLSN(flushed: LogSequenceNumber): Unit

  /** Inform backend which LSN has been applied on standby.
    *
    * It is safe to call this method in a thread different than the main thread.
    */
  def setAppliedLSN(applied: LogSequenceNumber): Unit

  /** Force send last received, flushed and applied LSN status to backend.
    */
  @throws[SQLException]
  def forceUpdateStatus(): Unit

  /** Returns true if replication stream was already closed.
    */
  def isClosed(): Boolean

  /** Stop replication changes from server and free resources.
    */
  @throws[SQLException]
  override def close(): Unit
}
