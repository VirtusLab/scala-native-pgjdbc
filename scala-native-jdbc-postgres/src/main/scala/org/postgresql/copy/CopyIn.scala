/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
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
