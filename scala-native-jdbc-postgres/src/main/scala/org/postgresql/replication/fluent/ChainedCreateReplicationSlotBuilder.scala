/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication.fluent

import org.postgresql.replication.fluent.logical.ChainedLogicalCreateSlotBuilder
import org.postgresql.replication.fluent.physical.ChainedPhysicalCreateSlotBuilder

/** Fluent interface for specify common parameters for Logical and Physical
  * replication.
  */
trait ChainedCreateReplicationSlotBuilder {

  /** Get the logical slot builder.
    *
    * @return
    *   not null fluent api
    */
  def logical(): ChainedLogicalCreateSlotBuilder

  /** Create physical replication stream for process wal logs in binary form.
    *
    * @return
    *   not null fluent api
    */
  def physical(): ChainedPhysicalCreateSlotBuilder
}
