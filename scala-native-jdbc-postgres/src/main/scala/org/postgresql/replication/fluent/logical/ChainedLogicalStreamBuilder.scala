/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication.fluent.logical

import org.postgresql.replication.PGReplicationStream
import org.postgresql.replication.fluent.ChainedCommonStreamBuilder

import java.sql.SQLException
import java.util.Properties

trait ChainedLogicalStreamBuilder
    extends ChainedCommonStreamBuilder[ChainedLogicalStreamBuilder] {

  /** Open logical replication stream.
    *
    * @return
    *   not null PGReplicationStream available for fetch data in logical form
    * @throws SQLException
    *   if there are errors
    */
  @throws[SQLException]
  def start(): PGReplicationStream

  def withSlotOption(
      optionName: String,
      optionValue: Boolean
  ): ChainedLogicalStreamBuilder

  def withSlotOption(
      optionName: String,
      optionValue: Int
  ): ChainedLogicalStreamBuilder

  def withSlotOption(
      optionName: String,
      optionValue: String
  ): ChainedLogicalStreamBuilder

  def withSlotOptions(options: Properties): ChainedLogicalStreamBuilder
}
