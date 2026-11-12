/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import java.io.{IOException, OutputStream}

class FixedLengthOutputStream(size: Int, target: OutputStream)
    extends OutputStream {
  private var written: Int = 0

  override def write(b: Int): Unit = {
    verifyAllowed(1)
    written += 1
    target.write(b)
  }

  override def write(buf: Array[Byte], offset: Int, len: Int): Unit = {
    if (offset < 0 || len < 0 || (offset + len) > buf.length) {
      throw new IndexOutOfBoundsException()
    } else if (len == 0) {
      return
    }
    verifyAllowed(len)
    target.write(buf, offset, len)
    written += len
  }

  def remaining(): Int = size - written

  private def verifyAllowed(wanted: Int): Unit = {
    if (remaining() < wanted) {
      throw new IOException(
        "Attempt to write more than the specified " + size + " bytes"
      )
    }
  }
}
