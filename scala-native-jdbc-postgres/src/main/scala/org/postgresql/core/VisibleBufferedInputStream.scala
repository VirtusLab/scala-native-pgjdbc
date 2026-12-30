/*
 * Copyright (c) 2006, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.util.ByteConverter

import java.io.{EOFException, IOException, InputStream}
import java.net.SocketTimeoutException

import scala.util.boundary
import scala.util.boundary.break

/** A faster version of BufferedInputStream. Does no synchronisation and allows
  * direct access to the used byte[] buffer.
  *
  * @author
  *   Mikko Tiihonen
  *
  * @param in
  *   The stream to buffer.
  * @param bufferSize
  *   The initial size of the buffer.
  */
class VisibleBufferedInputStream(in: InputStream, bufferSize: Int)
    extends InputStream {

  /** The wrapped input stream.
    */
  private val wrapped: InputStream = in

  /** The buffer.
    */
  private var buffer: Array[Byte] = new Array[Byte](
    if (bufferSize < VisibleBufferedInputStream.MINIMUM_READ)
      VisibleBufferedInputStream.MINIMUM_READ
    else bufferSize
  )

  /** Current read position in the buffer.
    */
  private var index: Int = 0

  /** How far is the buffer filled with valid data.
    */
  private var endIndex: Int = 0

  /** socket timeout has been requested
    */
  private var timeoutRequested: Boolean = false

  /** {@inheritDoc} */
  @throws[IOException]
  override def read(): Int = {
    if (ensureBytes(1)) {
      val b = buffer(index) & 0xff
      index += 1
      b
    } else {
      -1
    }
  }

  /** Reads an int2 value from the underlying stream as an unsigned integer
    * (0..65535).
    * @return
    *   int2 in the range of 0..65535
    * @throws IOException
    *   if an I/ O error occurs.
    */
  @throws[IOException]
  def readInt2(): Int = {
    if (ensureBytes(2)) {
      val res = ByteConverter.int2(buffer, index) & 0xffff
      index += 2
      res
    } else {
      throw new EOFException(
        "End of stream reached while trying to read integer2"
      )
    }
  }

  /** Reads an int4 value from the underlying stream.
    * @return
    *   int4 value from the underlying stream
    * @throws IOException
    *   if an I/ O error occurs.
    */
  @throws[IOException]
  def readInt4(): Int = {
    if (ensureBytes(4)) {
      val res = ByteConverter.int4(buffer, index)
      index += 4
      res
    } else {
      throw new EOFException(
        "End of stream reached while trying to read integer4"
      )
    }
  }

  /** Reads a byte from the buffer without advancing the index pointer.
    *
    * @return
    *   byte from the buffer without advancing the index pointer
    * @throws IOException
    *   if something wrong happens
    */
  @throws[IOException]
  def peek(): Int = {
    if (ensureBytes(1)) {
      buffer(index) & 0xff
    } else {
      -1
    }
  }

  /** Reads byte from the buffer without any checks. This method never reads
    * from the underlying stream. Before calling this method the [[ensureBytes]]
    * method must have been called.
    *
    * @return
    *   The next byte from the buffer.
    * @throws ArrayIndexOutOfBoundsException
    *   If ensureBytes was not called to make sure the buffer contains the byte.
    */
  def readRaw(): Byte = {
    // Java's buffer[index++]: index advances before the bounds check
    val i = index
    index = i + 1
    buffer(i)
  }

  /** Ensures that the buffer contains at least n bytes. This method invalidates
    * the buffer and index fields.
    *
    * @param n
    *   The amount of bytes to ensure exists in buffer
    * @return
    *   true if required bytes are available and false if EOF
    * @throws IOException
    *   If reading of the wrapped stream failed.
    */
  @throws[IOException]
  def ensureBytes(n: Int): Boolean =
    ensureBytes(n, true)

  /** Ensures that the buffer contains at least n bytes. This method invalidates
    * the buffer and index fields.
    *
    * @param n
    *   The amount of bytes to ensure exists in buffer
    * @param block
    *   whether or not to block the IO
    * @return
    *   true if required bytes are available and false if EOF or the parameter
    *   block was false and socket timeout occurred.
    * @throws IOException
    *   If reading of the wrapped stream failed.
    */
  @throws[IOException]
  def ensureBytes(n: Int, block: Boolean): Boolean = boundary {
    var required = n - endIndex + index
    while (required > 0) {
      if (!readMore(required, block)) {
        break(false)
      }
      required = n - endIndex + index
    }
    true
  }

  /** Reads more bytes into the buffer.
    *
    * @param wanted
    *   How much should be at least read.
    * @return
    *   True if at least some bytes were read.
    * @throws IOException
    *   If reading of the wrapped stream failed.
    */
  @throws[IOException]
  private def readMore(wanted: Int, block: Boolean): Boolean = boundary {
    if (endIndex == index) {
      index = 0
      endIndex = 0
    }
    var canFit = buffer.length - endIndex
    if (canFit < wanted) {
      // would the wanted bytes fit if we compacted the buffer
      // and still leave some slack
      if (index + canFit > wanted + VisibleBufferedInputStream.MINIMUM_READ) {
        compact()
      } else {
        doubleBuffer()
      }
      canFit = buffer.length - endIndex
    }
    var read = 0
    // Scala Native: `return false` inside try/catch becomes a flag tested after it. A break inside `try` throws
    // boundary.Break, and on Native a throw runs the system unwinder (docs/benchmark-results/2026-11-21-cpu.md).
    var nothingRead = false
    try {
      read = wrapped.read(buffer, endIndex, canFit)
      if (!block && read == 0) {
        nothingRead = true
      }
    } catch {
      case e: SocketTimeoutException =>
        if (!block) {
          nothingRead = true
        } else if (timeoutRequested) {
          throw e
        }
    }
    if (nothingRead) {
      break(false)
    }
    if (read < 0) {
      break(false)
    }
    endIndex += read
    true
  }

  /** Doubles the size of the buffer.
    */
  private def doubleBuffer(): Unit = {
    val buf = new Array[Byte](buffer.length * 2)
    moveBufferTo(buf)
    buffer = buf
  }

  /** Compacts the unread bytes of the buffer to the beginning of the buffer.
    */
  private def compact(): Unit =
    moveBufferTo(buffer)

  /** Moves bytes from the buffer to the beginning of the destination buffer.
    * Also sets the index and endIndex variables.
    *
    * @param dest
    *   The destination buffer.
    */
  private def moveBufferTo(dest: Array[Byte]): Unit = {
    val size = endIndex - index
    System.arraycopy(buffer, index, dest, 0, size)
    index = 0
    endIndex = size
  }

  /** {@inheritDoc} */
  @throws[IOException]
  override def read(to: Array[Byte], off0: Int, len0: Int): Int = boundary {
    var off = off0
    var len = len0
    if ((off | len | (off + len) | (to.length - (off + len))) < 0) {
      throw new IndexOutOfBoundsException()
    } else if (len == 0) {
      break(0)
    }

    // if the read would go to wrapped stream, but would result
    // in a small read then try read to the buffer instead
    var avail = endIndex - index
    if (len - avail < VisibleBufferedInputStream.MINIMUM_READ) {
      ensureBytes(len)
      avail = endIndex - index
    }

    // first copy from buffer
    if (avail > 0) {
      if (len <= avail) {
        System.arraycopy(buffer, index, to, off, len)
        index += len
        break(len)
      }
      System.arraycopy(buffer, index, to, off, avail)
      len -= avail
      off += avail
    }
    var read = avail

    // good place to reset index because the buffer is fully drained
    index = 0
    endIndex = 0

    // then directly from wrapped stream
    while ({
      var r = 0
      // Scala Native: `return read` from the catch becomes a flag tested after it (see readMore)
      var timedOut = false
      try {
        r = wrapped.read(to, off, len)
      } catch {
        case e: SocketTimeoutException =>
          if (read == 0 && timeoutRequested) {
            throw e
          }
          timedOut = true
      }
      if (timedOut) {
        break(read)
      }
      if (r <= 0) {
        break(if (read == 0) r else read)
      }
      read += r
      off += r
      len -= r
      len > 0
    }) ()

    read
  }

  /** {@inheritDoc} */
  @throws[IOException]
  override def skip(n0: Long): Long = {
    var n = n0
    val avail = endIndex - index
    if (avail >= n) {
      // Cast to int is safe here since the number of available bytes within the buffer
      // always fits within int
      index += n.toInt
      n
    } else {
      n -= avail
      index = 0
      endIndex = 0
      avail + wrapped.skip(n)
    }
  }

  /** {@inheritDoc} */
  @throws[IOException]
  override def available(): Int = {
    val avail = endIndex - index
    if (avail > 0) avail else wrapped.available()
  }

  /** {@inheritDoc} */
  @throws[IOException]
  override def close(): Unit =
    wrapped.close()

  /** Returns direct handle to the used buffer. Use the [[ensureBytes]] to
    * prefill required bytes the buffer and [[getIndex]] to fetch the current
    * position of the buffer.
    *
    * @return
    *   The underlying buffer.
    */
  def getBuffer(): Array[Byte] = buffer

  /** Returns the current read position in the buffer.
    *
    * @return
    *   the current read position in the buffer.
    */
  def getIndex(): Int = index

  /** Scans the length of the next null terminated string (C-style string) from
    * the stream.
    *
    * @return
    *   The length of the next null terminated string.
    * @throws IOException
    *   If reading of stream fails.
    * @throws EOFException
    *   If the stream did not contain any null terminators.
    */
  @throws[IOException]
  def scanCStringLength(): Int = boundary {
    var pos = index
    while (true) {
      while (pos < endIndex) {
        val b = buffer(pos)
        pos += 1
        if (b == '\u0000') {
          break(pos - index)
        }
      }
      if (!readMore(VisibleBufferedInputStream.STRING_SCAN_SPAN, true)) {
        throw new EOFException()
      }
      pos = index
    }
    // unreachable: the loop above only exits via break or throw
    throw new IllegalStateException()
  }

  def setTimeoutRequested(timeoutRequested: Boolean): Unit =
    this.timeoutRequested = timeoutRequested

  /** Returns the underlying stream.
    * @return
    *   the underlying stream
    */
  def getWrapped(): InputStream = wrapped
}

object VisibleBufferedInputStream {

  /** If a direct read to byte array is called that would require a smaller
    * read from the wrapped stream that MINIMUM_READ then first fill the buffer
    * and serve the bytes from there. Larger reads are directly done to the
    * provided byte array.
    */
  private val MINIMUM_READ: Int = 1024

  /** In how large spans is the C string zero-byte scanned.
    */
  private val STRING_SCAN_SPAN: Int = 1024
}
