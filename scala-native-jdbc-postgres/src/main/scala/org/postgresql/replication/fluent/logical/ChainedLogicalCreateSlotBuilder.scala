/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.replication.fluent.logical

import org.postgresql.replication.fluent.ChainedCommonCreateSlotBuilder

/** Logical replication slot specific parameters.
  */
trait ChainedLogicalCreateSlotBuilder
    extends ChainedCommonCreateSlotBuilder[ChainedLogicalCreateSlotBuilder] {

  /** Output plugin that should be use for decode physical represent WAL to some
    * logical form.
    *
    * @param outputPlugin
    *   not null name of the output plugin used for logical decoding
    * @return
    *   the logical slot builder
    */
  def withOutputPlugin(outputPlugin: String): ChainedLogicalCreateSlotBuilder
}
