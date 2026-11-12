/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.copy

import java.sql.SQLException

trait CopyOut extends CopyOperation {
  @throws[SQLException]
  def readFromCopy(): Array[Byte] | Null
  @throws[SQLException]
  def readFromCopy(block: Boolean): Array[Byte] | Null
}
