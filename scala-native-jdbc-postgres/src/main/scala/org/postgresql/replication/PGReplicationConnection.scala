/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication

import org.postgresql.replication.fluent.ChainedCreateReplicationSlotBuilder
import org.postgresql.replication.fluent.ChainedStreamBuilder

import java.sql.SQLException

/** Api available only if connection was create with required for replication
  * properties: PGProperty.REPLICATION and PGProperty.ASSUME_MIN_SERVER_VERSION.
  * Without it property building replication stream fail with exception.
  */
trait PGReplicationConnection {

  /** After start replication stream this connection not available to use for
    * another queries until replication stream will not close.
    *
    * @return
    *   not null fluent api for build replication stream
    */
  def replicationStream(): ChainedStreamBuilder

  /** Create replication slot, that can be next use in replicationStream().
    *
    * Replication slots provide an automated way to ensure that the master does
    * not remove WAL segments until they have been received by all standbys, and
    * that the master does not remove rows which could cause a recovery conflict
    * even when the standby is disconnected.
    *
    * @return
    *   not null fluent api for build create replication slot
    */
  def createReplicationSlot(): ChainedCreateReplicationSlotBuilder

  /** @param slotName
    *   not null replication slot name exists in database that should be drop
    * @throws SQLException
    *   if the replication slot cannot be dropped.
    */
  @throws[SQLException]
  def dropReplicationSlot(slotName: String): Unit
}
