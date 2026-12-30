/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication

import java.nio.ByteBuffer

final class LogSequenceNumber private (private val value: Long)
    extends Comparable[LogSequenceNumber] {

  def asLong(): Long = value

  def asString(): String = {
    val buf = ByteBuffer.allocate(8)
    buf.putLong(value)
    buf.position(0)
    val logicalXlog = buf.getInt()
    val segment = buf.getInt()
    String.format(
      "%X/%X",
      logicalXlog: java.lang.Integer,
      segment: java.lang.Integer
    )
  }

  override def equals(o: Any): Boolean = o match {
    case that: LogSequenceNumber => value == that.value
    case _                       => false
  }

  override def hashCode(): Int = (value ^ (value >>> 32)).toInt

  override def toString(): String = s"LSN{${asString()}}"

  override def compareTo(o: LogSequenceNumber): Int = {
    if (value == o.value) 0
    else if (value + Long.MinValue < o.value + Long.MinValue) -1
    else 1
  }
}

object LogSequenceNumber {
  val INVALID_LSN: LogSequenceNumber = LogSequenceNumber.valueOf(0L)

  def valueOf(value: Long): LogSequenceNumber = new LogSequenceNumber(value)

  def valueOf(strValue: String): LogSequenceNumber = {
    val slashIndex = strValue.lastIndexOf('/')
    if (slashIndex <= 0) return INVALID_LSN

    val logicalXLogStr = strValue.substring(0, slashIndex)
    val logicalXlog = java.lang.Long.parseLong(logicalXLogStr, 16).toInt
    val segmentStr = strValue.substring(slashIndex + 1)
    val segment = java.lang.Long.parseLong(segmentStr, 16).toInt

    val buf = ByteBuffer.allocate(8)
    buf.putInt(logicalXlog)
    buf.putInt(segment)
    buf.position(0)
    val value = buf.getLong()
    LogSequenceNumber.valueOf(value)
  }
}
