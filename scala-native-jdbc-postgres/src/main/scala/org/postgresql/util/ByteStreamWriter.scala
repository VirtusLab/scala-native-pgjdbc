/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import java.io.{IOException, OutputStream}
import java.nio.ByteBuffer

trait ByteStreamWriter {
  def getLength(): Int

  @throws[IOException]
  def writeTo(target: ByteStreamWriter.ByteStreamTarget): Unit
}

object ByteStreamWriter {
  trait ByteStreamTarget {
    def getOutputStream(): OutputStream
  }

  def of(buf: ByteBuffer*): ByteStreamWriter = {
    if (buf.length == 1) new ByteBufferByteStreamWriter(buf(0))
    else new ByteBuffersByteStreamWriter(buf.toArray)
  }
}
