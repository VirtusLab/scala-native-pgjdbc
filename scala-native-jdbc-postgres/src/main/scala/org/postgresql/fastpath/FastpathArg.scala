/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.fastpath

import org.postgresql.core.ParameterList
import org.postgresql.util.ByteStreamWriter

import java.nio.charset.Charset
import java.sql.SQLException

/** Each fastpath call requires an array of arguments, the number and type
  * dependent on the function being called.
  */
class FastpathArg(
    private val bytes: Array[Byte] | Null,
    private val bytesStart: Int,
    private val bytesLength: Int
) {

  /** Constructs an argument that consists of an integer value.
    *
    * @param value
    *   int value to set
    */
  def this(value: Int) = {
    this(
      {
        val b = new Array[Byte](4)
        b(3) = value.toByte
        b(2) = (value >> 8).toByte
        b(1) = (value >> 16).toByte
        b(0) = (value >> 24).toByte
        b
      },
      0,
      4
    )
  }

  /** Constructs an argument that consists of a long value.
    *
    * @param value
    *   long value to set
    */
  def this(value: Long) = {
    this(
      {
        val b = new Array[Byte](8)
        b(7) = value.toByte
        b(6) = (value >> 8).toByte
        b(5) = (value >> 16).toByte
        b(4) = (value >> 24).toByte
        b(3) = (value >> 32).toByte
        b(2) = (value >> 40).toByte
        b(1) = (value >> 48).toByte
        b(0) = (value >> 56).toByte
        b
      },
      0,
      8
    )
  }

  /** Constructs an argument that consists of an array of bytes.
    *
    * @param bytes
    *   array to store
    */
  def this(bytes: Array[Byte]) = this(bytes, 0, bytes.length)

  /** Constructs an argument that consists of a String.
    *
    * @param s
    *   String to store
    */
  def this(s: String) = this(s.getBytes(Charset.defaultCharset()))

  @throws[SQLException]
  private[fastpath] def populateParameter(
      params: ParameterList,
      index: Int
  ): Unit = {
    if (bytes == null) {
      params.setNull(index, 0)
    } else {
      params.setBytea(index, bytes, bytesStart, bytesLength)
    }
  }
}

object FastpathArg {
  def of(writer: ByteStreamWriter): FastpathArg =
    new ByteStreamWriterFastpathArg(writer)

  private class ByteStreamWriterFastpathArg(
      private val writer: ByteStreamWriter
  ) extends FastpathArg(null, 0, 0) {

    @throws[SQLException]
    override private[fastpath] def populateParameter(
        params: ParameterList,
        index: Int
    ): Unit =
      params.setBytea(index, writer)
  }
}
