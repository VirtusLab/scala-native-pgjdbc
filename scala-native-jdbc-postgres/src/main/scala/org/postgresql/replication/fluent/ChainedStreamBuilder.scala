/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication.fluent

import org.postgresql.replication.fluent.logical.ChainedLogicalStreamBuilder
import org.postgresql.replication.fluent.physical.ChainedPhysicalStreamBuilder

/** Start point for fluent API that build replication stream (logical or
  * physical). Api not thread safe, and can be use only for create single
  * stream.
  */
trait ChainedStreamBuilder {

  /** Create logical replication stream that decode raw wal logs by output
    * plugin to logical form.
    *
    * @return
    *   not null fluent api
    */
  def logical(): ChainedLogicalStreamBuilder

  /** Create physical replication stream for process wal logs in binary form.
    *
    * @return
    *   not null fluent api
    */
  def physical(): ChainedPhysicalStreamBuilder
}
