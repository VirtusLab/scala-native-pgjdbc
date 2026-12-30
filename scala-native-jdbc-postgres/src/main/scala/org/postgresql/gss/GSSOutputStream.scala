/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.gss

import org.postgresql.util.internal.PgBufferedOutputStream

import org.ietf.jgss.{GSSContext, GSSException, MessageProp}

import java.io.IOException

/** Creates GSS output stream.
  * @param out
  *   output stream for the encrypted data
  * @param gssContext
  *   gss context
  * @param messageProp
  *   message properties
  * @param maxTokenSize
  *   maximum length of the encrypted messages
  */
class GSSOutputStream @throws[GSSException] (
    out: PgBufferedOutputStream,
    private val gssContext: GSSContext,
    private val messageProp: MessageProp,
    maxTokenSize: Int
) extends PgBufferedOutputStream(
      out,
      GSSOutputStream.getBufferSize(gssContext, messageProp, maxTokenSize)
    ) {
  private val pgOut: PgBufferedOutputStream = out

  @throws[IOException]
  override protected def flushBuffer(): Unit = {
    if (count > 0) {
      writeWrapped(buf, 0, count)
      count = 0
    }
  }

  @throws[IOException]
  private def writeWrapped(b: Array[Byte], off: Int, len: Int): Unit = {
    try {
      val token = gssContext.wrap(b, off, len, messageProp)
      pgOut.writeInt4(token.length)
      pgOut.write(token, 0, token.length)
    } catch {
      case ex: GSSException =>
        throw new IOException(ex)
    }
  }

  @throws[IOException]
  override def write(b: Array[Byte], off0: Int, len0: Int): Unit = {
    var off = off0
    var len = len0
    if (count > 0) {
      // If there's some data in the buffer, combine both
      val avail = buf.length - count
      val prefixLength = Math.min(len, avail)
      System.arraycopy(b, off, buf, count, prefixLength)
      count += prefixLength
      off += prefixLength
      len -= prefixLength
      if (count == buf.length) {
        flushBuffer()
      }
    }
    // Write out the rest, chunk the writes, so we do not exceed the maximum encrypted message size
    while (len >= buf.length) {
      writeWrapped(b, off, buf.length)
      off += buf.length
      len -= buf.length
    }
    if (len != 0) {
      System.arraycopy(b, off, buf, 0, len)
      count += len
    }
  }

}

object GSSOutputStream {
  @throws[GSSException]
  private def getBufferSize(
      gssContext: GSSContext,
      messageProp: MessageProp,
      maxTokenSize: Int
  ): Int =
    gssContext.getWrapSizeLimit(
      messageProp.getQOP(),
      messageProp.getPrivacy(),
      maxTokenSize
    )
}
