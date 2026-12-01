/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication.fluent.logical

import org.postgresql.core.BaseConnection
import org.postgresql.replication.LogSequenceNumber
import org.postgresql.replication.ReplicationSlotInfo
import org.postgresql.replication.ReplicationType
import org.postgresql.replication.fluent.AbstractCreateSlotBuilder
import org.postgresql.util.GT
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

import java.sql.SQLException

class LogicalCreateSlotBuilder(connection: BaseConnection)
    extends AbstractCreateSlotBuilder[ChainedLogicalCreateSlotBuilder](
      connection
    )
    with ChainedLogicalCreateSlotBuilder {

  private var outputPlugin: String | Null = null

  override protected def self(): ChainedLogicalCreateSlotBuilder = this

  override def withOutputPlugin(
      outputPlugin: String
  ): ChainedLogicalCreateSlotBuilder = {
    this.outputPlugin = outputPlugin
    self()
  }

  @throws[SQLException]
  override def make(): ReplicationSlotInfo = {
    val plugin = this.outputPlugin
    if (plugin == null || plugin.isEmpty()) {
      throw new IllegalArgumentException(
        "OutputPlugin required parameter for logical replication slot"
      )
    }

    if (slotName == null || slotName.nn.isEmpty()) {
      throw new IllegalArgumentException("Replication slotName can't be null")
    }

    val statement = connection.createStatement()
    var result: java.sql.ResultSet | Null = null
    var slotInfo: ReplicationSlotInfo | Null = null
    try {
      val sql = String.format(
        "CREATE_REPLICATION_SLOT %s %s LOGICAL %s",
        slotName,
        if (temporaryOption) "TEMPORARY" else "",
        plugin
      )
      statement.execute(sql)
      result = statement.getResultSet()
      if (result != null && result.nn.next()) {
        val rs = result.nn
        slotInfo = new ReplicationSlotInfo(
          rs.getString("slot_name").nn,
          ReplicationType.LOGICAL,
          LogSequenceNumber.valueOf(rs.getString("consistent_point").nn),
          rs.getString("snapshot_name"),
          rs.getString("output_plugin")
        )
      } else {
        throw new PSQLException(
          GT.tr("{0} returned no results"),
          PSQLState.OBJECT_NOT_IN_STATE
        )
      }
    } finally {
      if (result != null) {
        result.nn.close()
      }
      statement.close()
    }
    slotInfo.nn
  }
}
