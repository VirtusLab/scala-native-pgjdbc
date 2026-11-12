/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import org.postgresql.replication.PGReplicationStream
import org.postgresql.replication.fluent.logical.LogicalReplicationOptions
import org.postgresql.replication.fluent.physical.PhysicalReplicationOptions

import java.sql.SQLException

trait ReplicationProtocol {
  @throws[SQLException]
  def startLogical(options: LogicalReplicationOptions): PGReplicationStream
  @throws[SQLException]
  def startPhysical(options: PhysicalReplicationOptions): PGReplicationStream
}
