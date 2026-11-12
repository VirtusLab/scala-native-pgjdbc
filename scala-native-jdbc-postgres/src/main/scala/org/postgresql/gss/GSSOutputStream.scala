/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.gss

import org.postgresql.util.internal.PgBufferedOutputStream

import java.io.{IOException, OutputStream}

/** Output stream that wraps each packet with GSS encryption.
  *
  * In the Scala Native reimplementation, libpq handles GSS encryption natively,
  * so this class is a stub that preserves the original API surface.
  */
class GSSOutputStream(
    out: PgBufferedOutputStream,
    maxTokenSize: Int
) extends PgBufferedOutputStream(out, maxTokenSize) {

  private val pgOut: PgBufferedOutputStream = out

  @throws[IOException]
  override protected def flushBuffer(): Unit = {
    throw new UnsupportedOperationException(
      "libpq handles GSS/SSPI authentication"
    )
  }

  @throws[IOException]
  override def write(b: Array[Byte], off: Int, len: Int): Unit = {
    throw new UnsupportedOperationException(
      "libpq handles GSS/SSPI authentication"
    )
  }
}
