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

  /** The amount of bytes to read on the next read. Currently, we nullify {@link #buffer}, so we
    * can't use {@code buffer.length}.
    */
  // The very first read multiplies the last buffer size by two, so we divide by two to get
  // the first read to be exactly the initial buffer size
  private var lastBufferSize: Int = INITIAL_BUFFER_SIZE / 2

  /** The buffer size.
    */
  private val maxBufferSize: Int = bsize

  /** The mark position.
    */
  private var markPosition: Long = 0L

  /** The limit.
    */
  // Treat -1 as no limit for backward compatibility
  private val limit: Long = if (limit0 == -1L) Long.MaxValue else limit0

  /** @param lo LargeObject to read from
    * @param bsize buffer size
    */
  def this(lo: LargeObject, bsize: Int) = this(lo, bsize, Long.MaxValue)

  // Scala: declared after the (LargeObject, int) constructor because a Scala secondary constructor
  // may only call a preceding one.
  /** @param lo LargeObject to read from
    */
  def this(lo: LargeObject) =
    this(lo, BlobInputStream.DEFAULT_MAX_BUFFER_SIZE)

  /** The minimum required to implement input stream.
    */
  @throws[IOException]
  override def read(): Int = {
    // Java: try (ResourceLock ignore = lock.obtain()) { ... } catch (SQLException e) { ... }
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
          // Don't hold the buffer while waiting for DB to respond
          // Note: lo.read(...) does not support "fetching the response into the user-provided buffer"
          // See https://github.com/pgjdbc/pgjdbc/issues/3043
          val nextBufferSize = getNextBufferSize(1)
          buffer = lo.read(nextBufferSize)
          bufferPosition = 0

          if (buffer.nn.length == 0) {
            // The lob does not produce any more data, so we are at the end of the stream
            return -1
          }
        }

        val currentBuffer = buffer.nn
        val ret = currentBuffer(bufferPosition) & 0xff

        bufferPosition += 1
        absolutePosition += 1
        if (bufferPosition >= currentBuffer.length) {
          // TODO: support buffer reuse in mark/reset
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

  /** Computes the next buffer size to use for reading data from the large object. The idea is to
    * avoid allocating too much memory, especially if the user will use just a few bytes of the data.
    * @param len estimated read request
    * @return next buffer size or {@link #maxBufferSize} if the buffer should not be increased
    */
  private def getNextBufferSize(len: Int): Int = {
    var nextBufferSize = Math.min(maxBufferSize, this.lastBufferSize * 2)
    if (len > nextBufferSize) {
      nextBufferSize = Math.min(maxBufferSize, Integer.highestOneBit(len * 2))
    }
    this.lastBufferSize = nextBufferSize
    nextBufferSize
  }

  @throws[IOException]
  override def read(dest: Array[Byte], off0: Int, len0: Int): Int = {
    var off = off0
    var len = len0
    if (len == 0) {
      return 0
    }
    // Java: try (ResourceLock ignore = lock.obtain()) { ... } -- no catch clause in pgjdbc
    val ignore = lock.obtain()
    try {
      var bytesCopied = 0
      val lo = getLo()

      // Check to make sure we aren't at the limit.
      if (absolutePosition >= limit) {
        return -1
      }

      // Check to make sure we are not going to read past the limit
      len = Math.min(len, Math.min(limit - absolutePosition, Integer.MAX_VALUE.toLong).toInt)

      // have we read anything into the buffer
      val buf = buffer
      if (buf != null) {
        // now figure out how much data is in the buffer
        val bytesInBuffer = buf.length - bufferPosition
        // figure out how many bytes the user wants
        val bytesToCopy = Math.min(len, bytesInBuffer)
        // copy them in
        System.arraycopy(buf, bufferPosition, dest, off, bytesToCopy)
        // move the buffer position
        bufferPosition += bytesToCopy
        if (bufferPosition >= buf.length) {
          // TODO: support buffer reuse in mark/reset
          buffer = null
          bufferPosition = 0
        }
        // position in the blob
        absolutePosition += bytesToCopy
        // increment offset
        off += bytesToCopy
        // decrement the length
        len -= bytesToCopy
        bytesCopied = bytesToCopy
      }

      if (len > 0) {
        val nextBufferSize = getNextBufferSize(len)
        // We are going to read data past the existing buffer, so we release the memory
        // before making a DB call
        buffer = null
        bufferPosition = 0
        var bytesRead = 0
        try {
          if (len >= nextBufferSize) {
            // Read directly into the user's buffer
            bytesRead = lo.read(dest, off, len)
          } else {
            // Refill the buffer and copy from it
            val newBuf = lo.read(nextBufferSize)
            buffer = newBuf
            // Note that actual number of bytes read may be less than requested
            bytesRead = Math.min(len, newBuf.length)
            System.arraycopy(newBuf, 0, dest, off, bytesRead)
            // If we at the end of the stream, and we just copied the last bytes,
            // we can release the buffer
            if (bytesRead == newBuf.length) {
              // TODO: if we want to reuse the buffer in mark/reset we should not release the
              //  buffer here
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
                Int.box(len)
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

  /** Closes this input stream and releases any system resources associated with the stream.
    *
    * <p>The <code>close</code> method of <code>InputStream</code> does nothing.</p>
    *
    * @throws IOException if an I/O error occurs.
    */
  @throws[IOException]
  override def close(): Unit = {
    var loId = 0L
    // Java: try (ResourceLock ignore = lock.obtain()) { ... } catch (SQLException e) { ... }
    try {
      val ignore = lock.obtain()
      try {
        val lo = this.lo
        if (lo != null) {
          loId = lo.getLongOID()
          lo.close()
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

  /** Marks the current position in this input stream. A subsequent call to the <code>reset</code>
    * method repositions this stream at the last marked position so that subsequent reads re-read the
    * same bytes.
    *
    * <p>The <code>readlimit</code> arguments tells this input stream to allow that many bytes to be
    * read before the mark position gets invalidated.</p>
    *
    * <p>The general contract of <code>mark</code> is that, if the method <code>markSupported</code>
    * returns <code>true</code>, the stream somehow remembers all the bytes read after the call to
    * <code>mark</code> and stands ready to supply those same bytes again if and whenever the method
    * <code>reset</code> is called. However, the stream is not required to remember any data at all
    * if more than <code>readlimit</code> bytes are read from the stream before <code>reset</code> is
    * called.</p>
    *
    * <p>Marking a closed stream should not have any effect on the stream.</p>
    *
    * @param readlimit the maximum limit of bytes that can be read before the mark position becomes
    *        invalid.
    * @see java.io.InputStream#reset()
    */
  override def mark(readlimit: Int): Unit = {
    val ignore = lock.obtain()
    try {
      markPosition = absolutePosition
    } finally {
      ignore.close()
    }
  }

  /** Repositions this stream to the position at the time the <code>mark</code> method was last
    * called on this input stream. NB: If mark is not called we move to the beginning.
    *
    * @see java.io.InputStream#mark(int)
    * @see java.io.IOException
    */
  @throws[IOException]
  override def reset(): Unit = {
    // Java: try (ResourceLock ignore = lock.obtain()) { ... } -- no catch clause in pgjdbc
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

  /** Tests if this input stream supports the <code>mark</code> and <code>reset</code> methods. The
    * <code>markSupported</code> method of <code>InputStream</code> returns <code>false</code>.
    *
    * @return <code>true</code> if this true type supports the mark and reset method;
    *         <code>false</code> otherwise.
    * @see java.io.InputStream#mark(int)
    * @see java.io.InputStream#reset()
    */
  override def markSupported(): Boolean = true

  @throws[IOException]
  private def getLo(): LargeObject = {
    val lo = this.lo
    if (lo == null) {
      throw new IOException("BlobOutputStream is closed")
    }
    lo
  }
}

object BlobInputStream {
  private[largeobject] val DEFAULT_MAX_BUFFER_SIZE: Int = 512 * 1024
  private[largeobject] val INITIAL_BUFFER_SIZE: Int = 64 * 1024
}
