/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import org.postgresql.core.FixedLengthOutputStream
import org.postgresql.core.v3.SqlSerializationContext

import java.io.{EOFException, IOException, InputStream, OutputStream}
import java.lang.StringBuilder
import java.sql.SQLException

/** Converts to and from the postgresql bytea datatype used by the backend.
  */
object PGbytea {
  private val MAX_3_BUFF_SIZE = 2 * 1024 * 1024

  /** Lookup table for each of the valid ascii code points (offset by '0') to
    * the 4 bit numeric value.
    */
  private val HEX_VALS: Array[Int] = {
    val arr = new Array[Int]('f' + 1 - '0')
    for (i <- 0 until 10) {
      arr(i) = i.toByte
    }
    for (i <- 0 until 6) {
      arr('A' + i - '0') = (10 + i).toByte
      arr('a' + i - '0') = (10 + i).toByte
    }
    arr
  }

  /** Converts a PG bytea raw value (i.e. the raw binary representation of the
    * bytea data type) into a java byte[].
    */
  @throws[SQLException]
  def toBytes(s: Array[Byte] | Null): Array[Byte] | Null = {
    if (s == null) return null
    if (s.length < 2 || s(0) != '\\' || s(1) != 'x') {
      return toBytesOctalEscaped(s)
    }
    toBytesHexEscaped(s)
  }

  private def toBytesHexEscaped(s: Array[Byte]): Array[Byte] = {
    val realLength = s.length - 2
    val output = new Array[Byte](realLength >>> 1)
    var i = 0
    while (i < realLength) {
      var v = getHex(s(2 + i)) << 4
      v |= getHex(s(3 + i))
      output(i >>> 1) = v.toByte
      i += 2
    }
    output
  }

  private def getHex(b: Byte): Int = HEX_VALS(b - '0')

  private def toBytesOctalEscaped(s: Array[Byte]): Array[Byte] = {
    val slength = s.length
    var correctSize = slength
    val buf: Array[Byte] =
      if (slength > MAX_3_BUFF_SIZE) {
        var i = 0
        while (i < slength) {
          val current = s(i)
          if (current == '\\') {
            i += 1
            val next = s(i)
            if (next == '\\') {
              correctSize -= 1
            } else {
              correctSize -= 3
            }
          }
          i += 1
        }
        new Array[Byte](correctSize)
      } else {
        new Array[Byte](slength)
      }

    var bufpos = 0
    var i = 0
    while (i < slength) {
      val nextbyte = s(i)
      if (nextbyte == '\\'.toByte) {
        i += 1
        val secondbyte = s(i)
        if (secondbyte == '\\'.toByte) {
          buf(bufpos) = '\\'.toByte
          bufpos += 1
        } else {
          i += 1
          val thirdbyte = s(i)
          i += 1
          val fourthbyte = s(i)
          var thebyte =
            (secondbyte - 48) * 64 + (thirdbyte - 48) * 8 + (fourthbyte - 48)
          if (thebyte > 127) {
            thebyte -= 256
          }
          buf(bufpos) = thebyte.toByte
          bufpos += 1
        }
      } else {
        buf(bufpos) = nextbyte
        bufpos += 1
      }
      i += 1
    }
    if (bufpos == correctSize) {
      buf
    } else {
      val result = new Array[Byte](bufpos)
      System.arraycopy(buf, 0, result, 0, bufpos)
      result
    }
  }

  /** Converts a java byte[] into a PG bytea string (i.e. the text
    * representation of the bytea data type).
    */
  def toPGString(buf: Array[Byte] | Null): String | Null = {
    if (buf == null) return null
    val sb = new StringBuilder(2 + 2 * buf.length)
    sb.append("\\x")
    appendHexString(sb, buf, 0, buf.length)
    sb.toString()
  }

  /** Appends given byte array as hex string.
    */
  def appendHexString(
      sb: StringBuilder,
      buf: Array[Byte],
      offset: Int,
      length: Int
  ): Unit = {
    var i = offset
    while (i < offset + length) {
      val element = buf(i)
      sb.append(Character.forDigit((element >> 4) & 0xf, 16))
      sb.append(Character.forDigit(element & 0xf, 16))
      i += 1
    }
  }

  /** Formats input object as bytea literal like '\xcafebabe'::bytea.
    */
  @deprecated("prefer toPGLiteral(Object, SqlSerializationContext)", "42.7.0")
  @throws[IOException]
  def toPGLiteral(value: AnyRef): String =
    toPGLiteral(value, SqlSerializationContext.of(true, true))

  /** Formats input object as bytea literal like '\xcafebabe'::bytea.
    */
  @throws[IOException]
  def toPGLiteral(value: AnyRef, context: SqlSerializationContext): String = {
    value match {
      case bytes: Array[Byte] =>
        val sb = new StringBuilder(bytes.length * 2 + 11)
        sb.append("'\\x")
        appendHexString(sb, bytes, 0, bytes.length)
        sb.append("'::bytea")
        sb.toString()

      case sw: StreamWrapper =>
        val bytes = sw.getBytes()
        if (context.getIdempotent() && bytes == null) {
          return "?"
        }
        var length = sw.getLength()
        val sb = new StringBuilder(length * 2 + 11)
        sb.append("'\\x")
        if (bytes != null) {
          appendHexString(sb, bytes, sw.getOffset(), length)
        } else if (length > 0) {
          val str = sw.getStream()
          val streamBuffer = new Array[Byte](8192)
          var read = 0
          var done = false
          while (length > 0 && !done) {
            read =
              str.read(streamBuffer, 0, Math.min(length, streamBuffer.length))
            if (read == -1) {
              done = true
            } else {
              appendHexString(sb, streamBuffer, 0, read)
              length -= read
            }
          }
          if (length > 0) {
            throw new EOFException(
              GT.tr(
                "Premature end of input stream, expected {0} bytes, but only read {1}.",
                sw.getLength().asInstanceOf[AnyRef],
                (sw.getLength() - length).asInstanceOf[AnyRef]
              )
            )
          }
        }
        sb.append("'::bytea")
        sb.toString()

      case bsw: ByteStreamWriter =>
        val len = bsw.getLength()
        val sb = new StringBuilder(len * 2 + 11)
        sb.append("'\\x")
        val str = new FixedLengthOutputStream(
          len,
          new OutputStream {
            override def write(b: Int): Unit = {
              sb.append(Character.forDigit((b >> 4) & 0xf, 16))
              sb.append(Character.forDigit(b & 0xf, 16))
            }

            override def write(b: Array[Byte], off: Int, len: Int): Unit =
              appendHexString(sb, b, off, len)
          }
        )
        bsw.writeTo(() => str)
        var i = 0
        while (i < str.remaining()) {
          sb.append("00")
          i += 1
        }
        sb.append("'::bytea")
        sb.toString()

      case _ =>
        throw new IllegalArgumentException(
          GT.tr(
            // Not as in pgjdbc: its single quote starts a quoted section of the MessageFormat pattern, so the
            // message comes out as "Cant convert {0} to {1} literal"
            "Can''t convert {0} to {1} literal",
            value.getClass.asInstanceOf[AnyRef],
            "bytea".asInstanceOf[AnyRef]
          )
        )
    }
  }
}
