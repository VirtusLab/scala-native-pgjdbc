/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.io.{IOException, InputStream, Reader}
import java.nio.{ByteBuffer, CharBuffer}
import java.nio.charset.{
  CharacterCodingException,
  CharsetEncoder,
  CoderResult,
  StandardCharsets
}

/** ReaderInputStream accepts a UTF-16 char stream (Reader) as input and
  * converts it to a UTF-8 byte stream (InputStream) as output.
  *
  * This is the inverse of java.io.InputStreamReader which converts a binary
  * stream to a character stream.
  */
class ReaderInputStream private[util] (reader: Reader, charBufferSize: Int)
    extends InputStream {

  if (reader == null) {
    throw new IllegalArgumentException("reader cannot be null")
  }

  // The standard UTF-8 encoder will only encode a UTF-16 surrogate pair
  // when both surrogates are available in the CharBuffer.
  if (charBufferSize < 2) {
    throw new IllegalArgumentException(
      "charBufferSize must be at least 2 chars"
    )
  }

  private val encoder: CharsetEncoder = StandardCharsets.UTF_8.newEncoder()
  // encoder.maxBytesPerChar() always returns 3.0 for UTF-8
  private val bbuf: ByteBuffer = {
    val b = ByteBuffer.allocate(3 * charBufferSize)
    b.flip() // prepare for subsequent write
    b
  }
  private val cbuf: CharBuffer = {
    val c = CharBuffer.allocate(charBufferSize)
    c.flip() // prepare for subsequent write
    c
  }

  /** true when all of the characters have been read from the reader into inbuf.
    */
  private var endOfInput: Boolean = false
  private val oneByte: Array[Byte] = new Array[Byte](1)

  def this(reader: Reader) =
    this(reader, ReaderInputStream.DEFAULT_CHAR_BUFFER_SIZE)

  @throws[IOException]
  private def advance(): Unit = {
    // Java assert (disabled by default, no -ea), not executed:
    // assert(!endOfInput)
    // Java assert (disabled by default, no -ea), not executed:
    // assert(
    // !bbuf.hasRemaining(),
    // "advance() should be called when output byte buffer is empty. bbuf: " + bbuf + ", as string: " + bbuf
    // .asCharBuffer()
    // .toString()
    // )
    // Java assert (disabled by default, no -ea), not executed:
    // assert(cbuf.remaining() < 2)

    // given that bbuf.capacity = 3 x cbuf.capacity, the only time that we should have a
    // remaining char is if the last char read was the 1st half of a surrogate pair
    if (cbuf.remaining() == 0) {
      cbuf.clear()
    } else {
      cbuf.compact()
    }

    val n = reader.read(cbuf) // read #1
    cbuf.flip()

    endOfInput = n == -1

    bbuf.clear()
    var result: CoderResult = encoder.encode(cbuf, bbuf, endOfInput)
    ReaderInputStream.checkEncodeResult(result)

    if (endOfInput) {
      result = encoder.flush(bbuf)
      ReaderInputStream.checkEncodeResult(result)
    }

    bbuf.flip()
  }

  @throws[IOException]
  override def read(): Int = {
    var res = 0
    while (res != -1) {
      res = read(oneByte)
      if (res > 0) {
        return oneByte(0) & 0xff
      }
    }
    -1
  }

  // The implementation of InputStream.read(byte[], int, int) silently ignores
  // an IOException thrown by overrides of the read() method.
  @throws[IOException]
  override def read(b: Array[Byte], off: Int, len: Int): Int = {
    if (b == null) {
      throw new NullPointerException()
    } else if (off < 0 || len < 0 || len > b.length - off) {
      throw new IndexOutOfBoundsException()
    } else if (len == 0) {
      return 0
    }
    if (endOfInput && !bbuf.hasRemaining()) {
      return -1
    }

    var offset = off
    var length = len
    var totalRead = 0
    while (length > 0 && !endOfInput) {
      if (bbuf.hasRemaining()) {
        val remaining = Math.min(length, bbuf.remaining())
        bbuf.get(b, offset, remaining)
        totalRead += remaining
        offset += remaining
        length -= remaining
        if (length == 0) {
          return totalRead
        }
      }
      advance()
    }
    if (endOfInput && !bbuf.hasRemaining() && totalRead == 0) {
      return -1
    }
    totalRead
  }

  @throws[IOException]
  override def close(): Unit = {
    endOfInput = true
    reader.close()
  }
}

object ReaderInputStream {
  private val DEFAULT_CHAR_BUFFER_SIZE: Int = 8 * 1024

  @throws[CharacterCodingException]
  private def checkEncodeResult(result: CoderResult): Unit = {
    if (result.isError()) {
      result.throwException()
    }
  }
}
