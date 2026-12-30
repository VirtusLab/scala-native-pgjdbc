/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication.fluent

import org.postgresql.replication.LogSequenceNumber

import java.util.concurrent.TimeUnit

/** Fluent interface for specify common parameters for Logical and Physical
  * replication.
  */
trait ChainedCommonStreamBuilder[T <: ChainedCommonStreamBuilder[T]] {

  /** Replication slots provide an automated way to ensure that the master does
    * not remove WAL segments until they have been received by all standbys, and
    * that the master does not remove rows which could cause a recovery conflict
    * even when the standby is disconnected.
    *
    * @param slotName
    *   not null replication slot already exists on server.
    * @return
    *   this instance as a fluent interface
    */
  def withSlotName(slotName: String): T

  /** Specifies the number of time between status packets sent back to the
    * server.
    *
    * @param time
    *   positive time
    * @param format
    *   format for specified time
    * @return
    *   not null fluent
    */
  def withStatusInterval(time: Int, format: TimeUnit): T

  /** Specify start position from which backend will start stream changes.
    *
    * @param lsn
    *   not null position from which need start replicate changes
    * @return
    *   not null fluent
    */
  def withStartPosition(lsn: LogSequenceNumber): T

  /** Specify if backend should flush data after receive notification from
    * client.
    *
    * @param automaticFlush
    *   true if advance FlushLSN to ServerLSN data after receive notification
    * @return
    *   not null fluent
    */
  def withAutomaticFlush(automaticFlush: Boolean): T
}
