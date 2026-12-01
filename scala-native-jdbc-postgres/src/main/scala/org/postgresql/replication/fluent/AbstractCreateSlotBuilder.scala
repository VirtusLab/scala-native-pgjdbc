/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication.fluent

import org.postgresql.core.BaseConnection
import org.postgresql.core.ServerVersion
import org.postgresql.util.GT

import java.sql.SQLFeatureNotSupportedException

abstract class AbstractCreateSlotBuilder[
    T <: ChainedCommonCreateSlotBuilder[T]
](
    protected val connection: BaseConnection
) extends ChainedCommonCreateSlotBuilder[T] {

  protected var slotName: String | Null = null
  protected var temporaryOption: Boolean = false

  protected def self(): T

  override def withSlotName(slotName: String): T = {
    this.slotName = slotName
    self()
  }

  @throws[SQLFeatureNotSupportedException]
  override def withTemporaryOption(): T = {
    if (!connection.haveMinimumServerVersion(ServerVersion.v10)) {
      throw new SQLFeatureNotSupportedException(
        GT.tr("Server does not support temporary replication slots")
      )
    }
    this.temporaryOption = true
    self()
  }
}
