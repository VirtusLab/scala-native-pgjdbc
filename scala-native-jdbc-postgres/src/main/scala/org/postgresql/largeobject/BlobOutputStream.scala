/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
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

  /** Size of the buffer (default 1K).
    */
  // Avoid "0" buffer size, and ensure the bufferSize will always be a power of two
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
  // Java: the primary constructor is BlobOutputStream(LargeObject lo, int bufferSize), where
  // bufferSize is the size of the buffer for single-byte writes.
  def this(lo: LargeObject) = this(lo, BlobOutputStream.DEFAULT_MAX_BUFFER_SIZE)

  /** Grows an internal buffer to ensure the extra bytes fit in the buffer.
    * @param extraBytes the number of extra bytes that should fit in the buffer
    * @return new buffer
    */
  private def growBuffer(extraBytes: Int): Array[Byte] = {
    val currentBuf = this.buf
    if (
      currentBuf != null && (currentBuf.length == maxBufferSize || currentBuf.length - bufferPosition >= extraBytes)
    ) {
      // Buffer is already large enough
      return currentBuf
    }
    // We use power-of-two buffers, so they align nicely with PostgreSQL's LargeObject slicing
    // By default PostgreSQL slices the data in 2KiB chunks
    val newSize = Math.min(
      maxBufferSize,
      Integer.highestOneBit(bufferPosition + extraBytes) * 2
    )
    val newBuffer = new Array[Byte](newSize)
    if (currentBuf != null && bufferPosition != 0) {
      // There was some data in the old buffer, copy it over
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
        // We have two parts of the data (it goes sequentially):
        // 1) Data in buf at positions [0, bufferPosition)
        // 2) Data in b at positions [off, off + len)
        // If the new data fits into the buffer, we just copy it there.
        // Otherwise, it might sound nice idea to just write them to the database, unfortunately,
        // it is not optimal, as PostgreSQL chunks LargeObjects into 2KiB rows.
        // That is why we would like to avoid writing a part of 2KiB chunk, and then issue overwrite
        // causing DB to load and update the row.
        //
        // In fact, LOBLKSIZE is BLCKSZ/4, so users might have different values, so we use
        // 8KiB write alignment for larger buffer sizes just in case.
        //
        //  | buf[0] ... buf[bufferPosition] | b[off] ... b[off + len] |
        //  |<----------------- totalData ---------------------------->|
        // If the total data does not align with 2048, we might have some remainder that we will
        // copy to the beginning of the buffer and write later.
        // The remainder can fall into either b (e.g. if the requested len is big enough):
        //
        //  | buf[0] ... buf[bufferPosition] | b[off] ........ b[off + len] |
        //  |<----------------- totalData --------------------------------->|
        //  |<-------writeFromBuf----------->|<-writeFromB->|<--tailLength->|
        //
        // or
        // buf (e.g. if the requested write len is small yet it does not fit into the max buffer size):
        //  | buf[0] .................... buf[bufferPosition] | b[off] .. b[off + len] |
        //  |<----------------- totalData -------------------------------------------->|
        //  |<-------writeFromBuf---------------->|<--------tailLength---------------->|
        // "writeFromB" will be zero in that case

        // We want aligned writes, so the write requests chunk nicely into large object rows
        val tailLength =
          if (maxBufferSize >= 8192) totalData % 8192
          else if (maxBufferSize >= 2048) totalData % 2048
          else 0

        if (totalData >= maxBufferSize) {
          // The resulting data won't fit into the buffer, so we flush the data to the database
          val writeFromBuffer = Math.min(bufferPosition, totalData - tailLength)
          val writeFromB = Math.max(0, totalData - writeFromBuffer - tailLength)
          if (currentBuf == null || bufferPosition <= 0) {
            // The buffer is empty, so we can write the data directly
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
            // There might be some data left in the buffer since we keep the tail
            if (writeFromBuffer >= bufferPosition) {
              // The buffer was fully written to the database
              bufferPosition = 0
            } else {
              // Copy the rest to the beginning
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

  /** Flushes this output stream and forces any buffered output bytes to be written out. The general
    * contract of <code>flush</code> is that calling it is an indication that, if any bytes
    * previously written have been buffered by the implementation of the output stream, such bytes
    * should immediately be written to their intended destination.
    *
    * @throws IOException if an I/O error occurs.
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
  private[largeobject] val DEFAULT_MAX_BUFFER_SIZE: Int = 512 * 1024
}
