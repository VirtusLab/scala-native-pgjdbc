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

abstract class AbstractStreamBuilder[T <: ChainedCommonStreamBuilder[T]]
    extends ChainedCommonStreamBuilder[T] {

  private val DEFAULT_STATUS_INTERVAL: Int =
    TimeUnit.SECONDS.toMillis(10L).toInt

  protected var statusIntervalMs: Int = DEFAULT_STATUS_INTERVAL
  protected var startPosition: LogSequenceNumber = LogSequenceNumber.INVALID_LSN
  protected var slotName: String | Null = null
  protected var automaticFlush: Boolean = true

  protected def self(): T

  override def withStatusInterval(time: Int, format: TimeUnit): T = {
    statusIntervalMs = TimeUnit.MILLISECONDS.convert(time.toLong, format).toInt
    self()
  }

  override def withStartPosition(lsn: LogSequenceNumber): T = {
    this.startPosition = lsn
    self()
  }

  override def withSlotName(slotName: String): T = {
    this.slotName = slotName
    self()
  }

  override def withAutomaticFlush(automaticFlush: Boolean): T = {
    this.automaticFlush = automaticFlush
    self()
  }
}
