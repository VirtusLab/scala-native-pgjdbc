/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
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
