/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication.fluent.physical

import org.postgresql.replication.PGReplicationStream
import org.postgresql.replication.fluent.ChainedCommonStreamBuilder

import java.sql.SQLException

trait ChainedPhysicalStreamBuilder
    extends ChainedCommonStreamBuilder[ChainedPhysicalStreamBuilder] {

  /** Open physical replication stream.
    *
    * @return
    *   not null PGReplicationStream available for fetch wal logs in binary form
    * @throws SQLException
    *   on error
    */
  @throws[SQLException]
  def start(): PGReplicationStream
}
