/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.copy

import org.postgresql.util.ByteStreamWriter

import java.sql.SQLException

trait CopyIn extends CopyOperation {
  @throws[SQLException]
  def writeToCopy(buf: Array[Byte], off: Int, siz: Int): Unit
  @throws[SQLException]
  def writeToCopy(from: ByteStreamWriter): Unit
  @throws[SQLException]
  def flushCopy(): Unit
  @throws[SQLException]
  def endCopy(): Long
}
