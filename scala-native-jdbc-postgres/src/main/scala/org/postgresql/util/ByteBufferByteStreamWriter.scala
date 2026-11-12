/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.Channels

class ByteBufferByteStreamWriter(private val buf: ByteBuffer)
    extends ByteStreamWriter {
  private val length: Int = buf.remaining()

  override def getLength(): Int = length

  @throws[IOException]
  override def writeTo(target: ByteStreamWriter.ByteStreamTarget): Unit = {
    if (buf.hasArray()) {
      target
        .getOutputStream()
        .write(buf.array(), buf.arrayOffset() + buf.position(), buf.remaining())
      return
    }
    val c = Channels.newChannel(target.getOutputStream())
    try c.write(buf)
    finally c.close()
  }
}
