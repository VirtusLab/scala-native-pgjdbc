/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication.fluent

import org.postgresql.replication.ReplicationSlotInfo

import java.sql.SQLException
import java.sql.SQLFeatureNotSupportedException

/** Fluent interface for specify common parameters for create Logical and
  * Physical replication slot.
  */
trait ChainedCommonCreateSlotBuilder[T <: ChainedCommonCreateSlotBuilder[T]] {

  /** @param slotName
    *   not null unique replication slot name for create.
    * @return
    *   T a slot builder
    */
  def withSlotName(slotName: String): T

  /** Temporary slots are not saved to disk and are automatically dropped on
    * error or when the session has finished.
    *
    * This feature is only supported by PostgreSQL versions >= 10.
    *
    * @return
    *   T a slot builder
    * @throws SQLFeatureNotSupportedException
    *   thrown if PostgreSQL version is less than 10.
    */
  @throws[SQLFeatureNotSupportedException]
  def withTemporaryOption(): T

  /** Create slot with specified parameters in database.
    *
    * @return
    *   ReplicationSlotInfo with the information of the created slot.
    * @throws SQLException
    *   on error
    */
  @throws[SQLException]
  def make(): ReplicationSlotInfo
}
