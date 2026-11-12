/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.replication

import org.postgresql.core.BaseConnection
import org.postgresql.replication.fluent.ChainedCreateReplicationSlotBuilder
import org.postgresql.replication.fluent.ChainedStreamBuilder
import org.postgresql.replication.fluent.ReplicationCreateSlotBuilder
import org.postgresql.replication.fluent.ReplicationStreamBuilder

import java.sql.SQLException

class PGReplicationConnectionImpl(private val connection: BaseConnection)
    extends PGReplicationConnection {

  override def replicationStream(): ChainedStreamBuilder =
    new ReplicationStreamBuilder(connection)

  override def createReplicationSlot(): ChainedCreateReplicationSlotBuilder =
    new ReplicationCreateSlotBuilder(connection)

  @throws[SQLException]
  override def dropReplicationSlot(slotName: String): Unit = {
    if (slotName == null || slotName.isEmpty()) {
      throw new IllegalArgumentException(
        "Replication slot name can't be null or empty"
      )
    }

    val statement = connection.createStatement()
    try {
      statement.execute("DROP_REPLICATION_SLOT " + slotName)
    } finally {
      statement.close()
    }
  }
}
