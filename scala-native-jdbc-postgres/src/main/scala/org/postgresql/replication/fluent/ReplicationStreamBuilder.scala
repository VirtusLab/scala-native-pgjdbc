/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication.fluent

import org.postgresql.core.BaseConnection
import org.postgresql.replication.PGReplicationStream
import org.postgresql.replication.fluent.logical.ChainedLogicalStreamBuilder
import org.postgresql.replication.fluent.logical.LogicalReplicationOptions
import org.postgresql.replication.fluent.logical.LogicalStreamBuilder
import org.postgresql.replication.fluent.logical.StartLogicalReplicationCallback
import org.postgresql.replication.fluent.physical.ChainedPhysicalStreamBuilder
import org.postgresql.replication.fluent.physical.PhysicalReplicationOptions
import org.postgresql.replication.fluent.physical.PhysicalStreamBuilder
import org.postgresql.replication.fluent.physical.StartPhysicalReplicationCallback

import java.sql.SQLException

class ReplicationStreamBuilder(private val baseConnection: BaseConnection)
    extends ChainedStreamBuilder {

  override def logical(): ChainedLogicalStreamBuilder =
    new LogicalStreamBuilder(new StartLogicalReplicationCallback {
      @throws[SQLException]
      override def start(
          options: LogicalReplicationOptions
      ): PGReplicationStream = {
        val protocol = baseConnection.getReplicationProtocol()
        protocol.startLogical(options)
      }
    })

  override def physical(): ChainedPhysicalStreamBuilder =
    new PhysicalStreamBuilder(new StartPhysicalReplicationCallback {
      @throws[SQLException]
      override def start(
          options: PhysicalReplicationOptions
      ): PGReplicationStream = {
        val protocol = baseConnection.getReplicationProtocol()
        protocol.startPhysical(options)
      }
    })
}
