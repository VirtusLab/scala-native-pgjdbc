/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.replication.fluent.logical

import org.postgresql.replication.PGReplicationStream

import java.sql.SQLException

trait StartLogicalReplicationCallback {
  @throws[SQLException]
  def start(options: LogicalReplicationOptions): PGReplicationStream
}
