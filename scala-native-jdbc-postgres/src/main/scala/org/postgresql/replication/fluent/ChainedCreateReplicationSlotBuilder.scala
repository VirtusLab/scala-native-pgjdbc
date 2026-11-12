/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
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
