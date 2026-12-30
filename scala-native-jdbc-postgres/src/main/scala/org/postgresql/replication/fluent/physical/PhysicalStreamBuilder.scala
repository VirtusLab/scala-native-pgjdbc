/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication.fluent.physical

import org.postgresql.replication.LogSequenceNumber
import org.postgresql.replication.PGReplicationStream
import org.postgresql.replication.fluent.AbstractStreamBuilder

import java.sql.SQLException

class PhysicalStreamBuilder(
    private val startCallback: StartPhysicalReplicationCallback
) extends AbstractStreamBuilder[ChainedPhysicalStreamBuilder]
    with ChainedPhysicalStreamBuilder
    with PhysicalReplicationOptions {

  override protected def self(): ChainedPhysicalStreamBuilder = this

  @throws[SQLException]
  override def start(): PGReplicationStream =
    startCallback.start(this)

  override def getSlotName(): String | Null = slotName

  override def getStartLSNPosition(): LogSequenceNumber = startPosition

  override def getStatusInterval(): Int = statusIntervalMs

  override def getAutomaticFlush(): Boolean = automaticFlush
}
