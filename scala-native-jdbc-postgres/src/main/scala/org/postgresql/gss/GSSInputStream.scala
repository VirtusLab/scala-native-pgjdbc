/*
 * Copyright (c) 2008, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.gss

import org.postgresql.util.ByteConverter
import org.postgresql.util.internal.Nullness.castNonNull

import org.ietf.jgss.{GSSContext, GSSException, MessageProp}

import java.io.{IOException, InputStream}

import scala.util.boundary
import scala.util.boundary.break

class GSSInputStream(
    private val wrapped: InputStream,
    private val gssContext: GSSContext,
    private val messageProp: MessageProp
) extends InputStream {
  // See https://www.postgresql.org/docs/current/protocol-flow.html#PROTOCOL-FLOW-GSSAPI
  // The server can be expected to not send encrypted packets of larger than 16kB to the client
  private var encrypted: Array[Byte] = new Array[Byte](16 * 1024)
  private var encryptedPos: Int = 0
  private var encryptedLength: Int = 0

  private var unencrypted: Array[Byte] | Null = null
  private var unencryptedPos: Int = 0

  private val int4Buf: Array[Byte] = new Array[Byte](4)
  private var lenPos: Int = 0

  private val int1Buf: Array[Byte] = new Array[Byte](1)

  @throws[IOException]
  override def read(): Int = {
    var res = 0
    while (res == 0) {
      res = read(int1Buf)
    }
    if (res == -1) -1 else int1Buf(0) & 0xff
  }

  @throws[IOException]
  override def read(buffer: Array[Byte], pos: Int, len: Int): Int = boundary {
    var n = 0
    // Server makes 16KiB frames, so we attempt several reads from the underlying stream
    // so we don't have to store the unencrypted buffer across GSSInputStream.read calls
    while (true) {
      // 1. Reading length from the wrapped stream
      if (lenPos < 4) {
        val res = readLength()
        if (res <= 0) {
          // Did not read "message length" fully, so we can't read encrypted message yet
          break(if (n == 0) res else n)
        }
      }

      // 2. Reading encrypted message from the wrapped stream
      if (encryptedPos < encryptedLength) {
        val res = readEncryptedBytesAndUnwrap()
        if (res <= 0) {
          // Did not read encrypted message fully, so we can't deliver decrypted data yet
          break(if (n == 0) res else n)
        }
      }

      // 3. Reading unencrypted message into the user-provided buffer
      val unencrypted = castNonNull(this.unencrypted)
      val copyLength = Math.min(len - n, unencrypted.length - unencryptedPos)
      System.arraycopy(unencrypted, unencryptedPos, buffer, pos + n, copyLength)
      unencryptedPos += copyLength
      n += copyLength
      if (unencryptedPos == unencrypted.length) {
        // Start reading the new message on the next read
        lenPos = 0
        encryptedPos = 0
        this.unencrypted = null
      }
      if (n >= len || wrapped.available() <= 0) {
        break(n)
      }
    }
    n
  }

  /** Reads the length of the wrapper message.
    *
    * @return
    *   -1 of end of stream reached, 0 if length is not fully read yet, and 1
    *   if length is fully read
    * @throws IOException
    *   if read fails
    */
  @throws[IOException]
  private def readLength(): Int = {
    // Scala Native: a result and a loop flag, not nested boundaries. With nested boundaries every break throws
    // boundary.Break, and on Native a throw runs the system unwinder; this runs on every read of a
    // GSS-encrypted connection (docs/benchmark-results/2026-11-21-cpu.md).
    var result = 1
    var reading = true
    while (reading) {
      val res = wrapped.read(int4Buf, lenPos, 4 - lenPos)
      if (res == -1) {
        result = -1
        reading = false
      } else {
        lenPos += res
        if (lenPos == 4) {
          reading = false
        } else if (wrapped.available() <= 0) {
          // Did not read "message length" fully, and there's no more bytes available, so stop trying
          result = 0
          reading = false
        }
      }
    }
    if (result == 1) {
      encryptedLength = ByteConverter.int4(int4Buf, 0)
      if (encrypted.length < encryptedLength) {
        // If the buffer is too small, reallocate
        encrypted = new Array[Byte](encryptedLength)
      }
    }
    result
  }

  /** Reads the encrypted message, and unwraps it.
    *
    * @return
    *   -1 of end of stream reached, 0 if the message is not fully read yet,
    *   and 1 if length is fully read
    * @throws IOException
    *   if read fails
    */
  @throws[IOException]
  private def readEncryptedBytesAndUnwrap(): Int = {
    // Scala Native: a result and a loop flag, not nested boundaries (see readLength)
    var result = 1
    var reading = true
    while (reading) {
      val res =
        wrapped.read(encrypted, encryptedPos, encryptedLength - encryptedPos)
      if (res == -1) {
        // Should we raise something like "incomplete GSS message due to end of input stream"?
        result = -1
        reading = false
      } else {
        encryptedPos += res
        if (encryptedPos == encryptedLength) {
          reading = false
        } else if (wrapped.available() <= 0) {
          // The encrypted message is not yet ready, so we can't read user data yet
          result = 0
          reading = false
        }
      }
    }
    if (result == 1) {
      try {
        this.unencrypted =
          gssContext.unwrap(encrypted, 0, encryptedLength, messageProp)
      } catch {
        case e: GSSException =>
          throw new IOException(e)
      }
      unencryptedPos = 0
    }
    result
  }
}
