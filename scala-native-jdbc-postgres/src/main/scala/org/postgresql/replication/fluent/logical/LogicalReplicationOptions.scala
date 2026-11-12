/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.replication.fluent.logical

import org.postgresql.replication.fluent.CommonOptions
import java.util.Properties

trait LogicalReplicationOptions extends CommonOptions {
  override def getSlotName(): String | Null
  def getSlotOptions(): Properties
}
