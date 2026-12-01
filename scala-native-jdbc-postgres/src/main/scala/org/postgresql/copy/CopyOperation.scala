/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.copy

import java.sql.SQLException

trait CopyOperation {
  def getFieldCount(): Int
  def getFormat(): Int
  def getFieldFormat(field: Int): Int
  def isActive(): Boolean
  @throws[SQLException]
  def cancelCopy(): Unit
  def getHandledRowCount(): Long
}
