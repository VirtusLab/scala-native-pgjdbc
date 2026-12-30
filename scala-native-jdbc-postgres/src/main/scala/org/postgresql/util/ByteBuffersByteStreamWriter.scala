/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.Channels

private[util] class ByteBuffersByteStreamWriter(
    private val buffers: Array[ByteBuffer]
) extends ByteStreamWriter {
  private val length: Int = {
    var len = 0
    for (buffer <- buffers) len += buffer.remaining()
    len
  }

  override def getLength(): Int = length

  @throws[IOException]
  override def writeTo(target: ByteStreamWriter.ByteStreamTarget): Unit = {
    var allArraysAreAccessible = true
    for (buffer <- buffers) {
      if (!buffer.hasArray()) allArraysAreAccessible = false
    }

    val os = target.getOutputStream()
    if (allArraysAreAccessible) {
      for (buffer <- buffers)
        os.write(
          buffer.array(),
          buffer.arrayOffset() + buffer.position(),
          buffer.remaining()
        )
      return
    }
    val c = Channels.newChannel(os)
    try {
      for (buffer <- buffers) {
        if (buffer.hasArray())
          os.write(
            buffer.array(),
            buffer.arrayOffset() + buffer.position(),
            buffer.remaining()
          )
        else
          c.write(buffer)
      }
    } finally c.close()
  }
}
