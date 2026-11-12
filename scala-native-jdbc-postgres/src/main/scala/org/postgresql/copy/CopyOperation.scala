/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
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
