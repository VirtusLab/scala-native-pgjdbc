/*
 * Copyright (c) 2024, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util.internal

import org.postgresql.util.{ByteConverter, GT}

import java.io.{
  EOFException,
  FilterOutputStream,
  IOException,
  InputStream,
  OutputStream
}
import java.util.Arrays

class PgBufferedOutputStream(out: OutputStream, bufferSize: Int)
    extends FilterOutputStream(out) {

  protected val buf: Array[Byte] = new Array[Byte](bufferSize)
  protected var count: Int = 0

  @throws[IOException]
  protected def flushBuffer(): Unit = {
    if (count > 0) {
      out.write(buf, 0, count)
      count = 0
    }
  }

  @throws[IOException]
  override def flush(): Unit = {
    flushBuffer()
    super.flush()
  }

  @throws[IOException]
  def writeInt2(v: Int): Unit = {
    if (buf.length - count < 2) flushBuffer()
    val c = count
    ByteConverter.int2(buf, c, v)
    count = c + 2
  }

  @throws[IOException]
  def writeInt4(v: Int): Unit = {
    if (buf.length - count < 4) flushBuffer()
    val c = count
    ByteConverter.int4(buf, c, v)
    count = c + 4
  }

  @throws[IOException]
  override def write(b: Int): Unit = {
    if (count >= buf.length) flushBuffer()
    buf(count) = b.toByte
    count += 1
  }

  @throws[IOException]
  override def write(b: Array[Byte], off: Int, len: Int): Unit = {
    if (len == 0) return

    var o = off
    var l = len

    if (count > 0) {
      val avail = buf.length - count
      if (avail + buf.length <= l) {
        flushBuffer()
        out.write(b, o, l)
        return
      }
      val prefixLength = Math.min(l, avail)
      System.arraycopy(b, o, buf, count, prefixLength)
      count += prefixLength
      o += prefixLength
      l -= prefixLength
      if (count == buf.length) flushBuffer()
      if (l == 0) return
    }

    if (l >= buf.length) {
      out.write(b, o, l)
      return
    }
    System.arraycopy(b, o, buf, 0, l)
    count = l
  }

  @throws[IOException]
  def write(inStream: InputStream, remaining: Int): Unit = {
    val expectedLength = remaining
    var rem = remaining

    while (rem > 0) {
      val readSize = Math.min(rem, buf.length - count)
      val readCount =
        try {
          inStream.read(buf, count, readSize)
        } catch {
          case e: IOException => throw new SourceStreamIOException(rem, e)
        }

      if (readCount < 0) {
        throw new SourceStreamIOException(
          rem,
          new EOFException(
            GT.tr(
              "Premature end of input stream, expected {0} bytes, but only read {1}.",
              expectedLength.asInstanceOf[AnyRef],
              (expectedLength - rem).asInstanceOf[AnyRef]
            )
          )
        )
      }

      count += readCount
      rem -= readCount
      if (count == buf.length) flushBuffer()
    }
  }

  @throws[IOException]
  def writeZeros(len: Int): Unit = {
    val startPos = count
    var remaining = len
    if (count > 0) {
      val avail = buf.length - count
      val prefixLength = Math.min(remaining, avail)
      Arrays.fill(buf, count, count + prefixLength, 0.toByte)
      count += prefixLength
      remaining -= prefixLength
      if (count == buf.length) flushBuffer()
      if (remaining == 0) return
    }
    Arrays.fill(buf, 0, Math.min(startPos, remaining), 0.toByte)

    while (remaining >= buf.length) {
      count = buf.length
      flushBuffer()
      remaining -= buf.length
    }
    count = remaining
  }
}
