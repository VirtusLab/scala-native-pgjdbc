/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.largeobject

import org.postgresql.jdbc.ResourceLock
import org.postgresql.util.GT

import java.io.{IOException, InputStream}
import java.sql.SQLException

/** This is an implementation of an InputStream from a large object.
  */
class BlobInputStream(lo0: LargeObject, bsize: Int, limit0: Long)
    extends InputStream {
  import BlobInputStream._

  /** The parent LargeObject.
    */
  private var lo: LargeObject | Null = lo0
  private val lock = new ResourceLock()

  /** The absolute position.
    */
  private var absolutePosition: Long = 0L

  /** Buffer used to improve performance.
    */
  private var buffer: Array[Byte] | Null = null

  /** Position within buffer.
    */
  private var bufferPosition: Int = 0

  /** The amount of bytes to read on the next read.
    */
  private var lastBufferSize: Int = INITIAL_BUFFER_SIZE / 2

  /** The buffer size.
    */
  private val maxBufferSize: Int = bsize

  /** The mark position.
    */
  private var markPosition: Long = 0L

  /** The limit.
    */
  private val limit: Long = if (limit0 == -1L) Long.MaxValue else limit0

  def this(lo: LargeObject) =
    this(lo, BlobInputStream.DEFAULT_MAX_BUFFER_SIZE, Long.MaxValue)

  def this(lo: LargeObject, bsize: Int) = this(lo, bsize, Long.MaxValue)

  /** The minimum required to implement input stream.
    */
  override def read(): Int = {
    try {
      val ignore = lock.obtain()
      try {
        val lo = getLo()
        if (absolutePosition >= limit) {
          buffer = null
          bufferPosition = 0
          return -1
        }
        // read more in if necessary
        val buf = buffer
        if (buf == null || bufferPosition >= buf.length) {
          val nextBufferSize = getNextBufferSize(1)
          buffer = lo.read(nextBufferSize)
          bufferPosition = 0

          if (buffer.nn.length == 0) {
            return -1
          }
        }

        val currentBuffer = buffer.nn
        val ret = currentBuffer(bufferPosition) & 0xff

        bufferPosition += 1
        absolutePosition += 1
        if (bufferPosition >= currentBuffer.length) {
          buffer = null
          bufferPosition = 0
        }

        ret
      } finally {
        ignore.close()
      }
    } catch {
      case e: SQLException =>
        val loId = if (lo == null) -1L else lo.nn.getLongOID()
        throw new IOException(
          GT.tr(
            "Can not read data from large object {0}, position: {1}, buffer size: {2}",
            Long.box(loId),
            Long.box(absolutePosition),
            Int.box(lastBufferSize)
          ),
          e
        )
    }
  }

  /** Computes the next buffer size to use for reading data from the large
    * object.
    */
  private def getNextBufferSize(len: Int): Int = {
    var nextBufferSize = Math.min(maxBufferSize, this.lastBufferSize * 2)
    if (len > nextBufferSize) {
      nextBufferSize = Math.min(maxBufferSize, Integer.highestOneBit(len * 2))
    }
    this.lastBufferSize = nextBufferSize
    nextBufferSize
  }

  override def read(dest: Array[Byte], off: Int, len: Int): Int = {
    if (len == 0) return 0
    try {
      val ignore = lock.obtain()
      try {
        var bytesCopied = 0
        val lo = getLo()
        var currentOff = off
        var remaining = len

        // Check to make sure we aren't at the limit.
        if (absolutePosition >= limit) {
          return -1
        }

        // Check to make sure we are not going to read past the limit
        remaining = Math.min(
          remaining,
          Math.min(limit - absolutePosition, Integer.MAX_VALUE).toInt
        )

        // have we read anything into the buffer
        val buf = buffer
        if (buf != null) {
          val bytesInBuffer = buf.length - bufferPosition
          val bytesToCopy = Math.min(remaining, bytesInBuffer)
          System.arraycopy(buf, bufferPosition, dest, currentOff, bytesToCopy)
          bufferPosition += bytesToCopy
          if (bufferPosition >= buf.length) {
            buffer = null
            bufferPosition = 0
          }
          absolutePosition += bytesToCopy
          currentOff += bytesToCopy
          remaining -= bytesToCopy
          bytesCopied = bytesToCopy
        }

        if (remaining > 0) {
          val nextBufferSize = getNextBufferSize(remaining)
          buffer = null
          bufferPosition = 0
          var bytesRead = 0
          try {
            if (remaining >= nextBufferSize) {
              bytesRead = lo.read(dest, currentOff, remaining)
            } else {
              buffer = lo.read(nextBufferSize)
              val newBuf = buffer.nn
              bytesRead = Math.min(remaining, newBuf.length)
              System.arraycopy(newBuf, 0, dest, currentOff, bytesRead)
              if (bytesRead == newBuf.length) {
                buffer = null
                bufferPosition = 0
              } else {
                bufferPosition = bytesRead
              }
            }
          } catch {
            case ex: SQLException =>
              throw new IOException(
                GT.tr(
                  "Can not read data from large object {0}, position: {1}, buffer size: {2}",
                  Long.box(lo.getLongOID()),
                  Long.box(absolutePosition),
                  Int.box(remaining)
                ),
                ex
              )
          }
          bytesCopied += bytesRead
          absolutePosition += bytesRead
        }
        if (bytesCopied == 0) -1 else bytesCopied
      } finally {
        ignore.close()
      }
    }
  }

  /** Closes this input stream and releases any system resources associated with
    * the stream.
    */
  override def close(): Unit = {
    var loId = 0L
    try {
      val ignore = lock.obtain()
      try {
        val currentLo = this.lo
        if (currentLo != null) {
          loId = currentLo.getLongOID()
          currentLo.close()
        }
        this.lo = null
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

  /** Marks the current position in this input stream.
    */
  override def mark(readlimit: Int): Unit = {
    val ignore = lock.obtain()
    try {
      markPosition = absolutePosition
    } finally {
      ignore.close()
    }
  }

  /** Repositions this stream to the position at the time the mark method was
    * last called.
    */
  override def reset(): Unit = {
    try {
      val ignore = lock.obtain()
      try {
        val lo = getLo()
        val loId = lo.getLongOID()
        try {
          if (markPosition <= Integer.MAX_VALUE) {
            lo.seek(markPosition.toInt)
          } else {
            lo.seek64(markPosition, LargeObject.SEEK_SET)
          }
          buffer = null
          absolutePosition = markPosition
        } catch {
          case e: SQLException =>
            throw new IOException(
              GT.tr(
                "Can not reset stream for large object {0} to position {1}",
                Long.box(loId),
                Long.box(markPosition)
              ),
              e
            )
        }
      } finally {
        ignore.close()
      }
    }
  }

  /** Tests if this input stream supports the mark and reset methods.
    */
  override def markSupported(): Boolean = true

  private def getLo(): LargeObject = {
    if (lo == null) {
      throw new IOException("BlobOutputStream is closed")
    }
    lo.nn
  }
}

object BlobInputStream {
  val DEFAULT_MAX_BUFFER_SIZE: Int = 512 * 1024
  val INITIAL_BUFFER_SIZE: Int = 64 * 1024
}
