/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.largeobject

import org.postgresql.jdbc.ResourceLock
import org.postgresql.util.{ByteStreamWriter, GT}

import java.io.{IOException, OutputStream}
import java.nio.ByteBuffer
import java.sql.SQLException

/** This implements a basic output stream that writes to a LargeObject.
  */
class BlobOutputStream(lo0: LargeObject, bufferSize: Int) extends OutputStream {
  import BlobOutputStream._

  /** The parent LargeObject.
    */
  private var lo: LargeObject | Null = lo0
  private val lock = new ResourceLock()

  /** Buffer.
    */
  private var buf: Array[Byte] | Null = null

  /** Size of the buffer.
    */
  private val maxBufferSize: Int =
    Integer.highestOneBit(Math.max(bufferSize, 1))

  /** Position within the buffer.
    */
  private var bufferPosition: Int = 0

  /** Create an OutputStream to a large object.
    *
    * @param lo
    *   LargeObject
    */
  def this(lo: LargeObject) = this(lo, BlobOutputStream.DEFAULT_MAX_BUFFER_SIZE)

  /** Grows an internal buffer to ensure the extra bytes fit in the buffer.
    */
  private def growBuffer(extraBytes: Int): Array[Byte] = {
    val currentBuf = this.buf
    if (
      currentBuf != null && (currentBuf.length == maxBufferSize || currentBuf.length - bufferPosition >= extraBytes)
    ) {
      return currentBuf
    }
    val newSize = Math.min(
      maxBufferSize,
      Integer.highestOneBit(bufferPosition + extraBytes) * 2
    )
    val newBuffer = new Array[Byte](newSize)
    if (currentBuf != null && bufferPosition != 0) {
      System.arraycopy(currentBuf, 0, newBuffer, 0, bufferPosition)
    }
    this.buf = newBuffer
    newBuffer
  }

  override def write(b: Int): Unit = {
    var loId = 0L
    try {
      val ignore = lock.obtain()
      try {
        val lo = checkClosed()
        loId = lo.getLongOID()
        val buf = growBuffer(16)
        if (bufferPosition >= buf.length) {
          lo.write(buf)
          bufferPosition = 0
        }
        buf(bufferPosition) = b.toByte
        bufferPosition += 1
      } finally {
        ignore.close()
      }
    } catch {
      case e: SQLException =>
        throw new IOException(
          GT.tr(
            "Can not write data to large object {0}, requested write length: {1}",
            Long.box(loId),
            Int.box(1)
          ),
          e
        )
    }
  }

  override def write(b: Array[Byte], off: Int, len: Int): Unit = {
    var loId = 0L
    try {
      val ignore = lock.obtain()
      try {
        val lo = checkClosed()
        loId = lo.getLongOID()
        val currentBuf = this.buf
        var currentOff = off
        var remaining = len
        val totalData = bufferPosition + remaining

        val tailLength =
          if (maxBufferSize >= 8192) totalData % 8192
          else if (maxBufferSize >= 2048) totalData % 2048
          else 0

        if (totalData >= maxBufferSize) {
          val writeFromBuffer = Math.min(bufferPosition, totalData - tailLength)
          val writeFromB = Math.max(0, totalData - writeFromBuffer - tailLength)
          if (currentBuf == null || bufferPosition <= 0) {
            lo.write(b, currentOff, writeFromB)
          } else {
            if (writeFromB == 0) {
              lo.write(currentBuf, 0, writeFromBuffer)
            } else {
              lo.write(
                ByteStreamWriter.of(
                  ByteBuffer.wrap(currentBuf, 0, writeFromBuffer),
                  ByteBuffer.wrap(b, currentOff, writeFromB)
                )
              )
            }
            if (writeFromBuffer >= bufferPosition) {
              bufferPosition = 0
            } else {
              System.arraycopy(
                currentBuf,
                writeFromBuffer,
                currentBuf,
                0,
                bufferPosition - writeFromBuffer
              )
              bufferPosition -= writeFromBuffer
            }
          }
          remaining -= writeFromB
          currentOff += writeFromB
        }
        if (remaining > 0) {
          val buf = growBuffer(remaining)
          System.arraycopy(b, currentOff, buf, bufferPosition, remaining)
          bufferPosition += remaining
        }
      } finally {
        ignore.close()
      }
    } catch {
      case e: SQLException =>
        throw new IOException(
          GT.tr(
            "Can not write data to large object {0}, requested write length: {1}",
            Long.box(loId),
            Int.box(len)
          ),
          e
        )
    }
  }

  /** Flushes this output stream and forces any buffered output bytes to be
    * written out.
    */
  override def flush(): Unit = {
    var loId = 0L
    try {
      val ignore = lock.obtain()
      try {
        val lo = checkClosed()
        loId = lo.getLongOID()
        val currentBuf = this.buf
        if (currentBuf != null && bufferPosition > 0) {
          lo.write(currentBuf, 0, bufferPosition)
        }
        bufferPosition = 0
      } finally {
        ignore.close()
      }
    } catch {
      case e: SQLException =>
        throw new IOException(
          GT.tr("Can not flush large object {0}", Long.box(loId)),
          e
        )
    }
  }

  override def close(): Unit = {
    var loId = 0L
    try {
      val ignore = lock.obtain()
      try {
        val currentLo = this.lo
        if (currentLo != null) {
          loId = currentLo.getLongOID()
          flush()
          currentLo.close()
          this.lo = null
        }
      } finally {
        ignore.close()
      }
    } catch {
      case e: SQLException =>
        throw new IOException(
          GT.tr("Can not close large object {0}", Long.box(loId)),
          e
        )
    }
  }

  private def checkClosed(): LargeObject = {
    if (lo == null) {
      throw new IOException("BlobOutputStream is closed")
    }
    lo.nn
  }
}

object BlobOutputStream {
  val DEFAULT_MAX_BUFFER_SIZE: Int = 512 * 1024
}
