/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import org.postgresql.core.Encoding

import java.io.{ByteArrayOutputStream, IOException}
import java.sql.SQLException
import java.util.{HashMap, Map as JMap}

object HStoreConverter {

  @throws[SQLException]
  def fromBytes(
      b: Array[Byte],
      encoding: Encoding
  ): JMap[String, String | Null] = {
    val m: JMap[String, String | Null] = new HashMap[String, String | Null]()
    var pos = 0
    val numElements = ByteConverter.int4(b, pos)
    pos += 4
    try {
      var i = 0
      while (i < numElements) {
        val keyLen = ByteConverter.int4(b, pos)
        pos += 4
        val key = encoding.decode(b, pos, keyLen)
        pos += keyLen
        val valLen = ByteConverter.int4(b, pos)
        pos += 4
        val v: String | Null =
          if (valLen == -1) {
            null
          } else {
            val s = encoding.decode(b, pos, valLen)
            pos += valLen
            s
          }
        m.put(key, v)
        i += 1
      }
    } catch {
      case ioe: IOException =>
        throw new PSQLException(
          GT.tr(
            "Invalid character data was found.  This is most likely caused by stored data containing characters that are invalid for the character set the database was created in.  The most common example of this is storing 8bit data in a SQL_ASCII database."
          ),
          PSQLState.DATA_ERROR,
          ioe
        )
    }
    m
  }

  @throws[SQLException]
  def toBytes(m: JMap[?, ?], encoding: Encoding): Array[Byte] = {
    val baos = new ByteArrayOutputStream(4 + 10 * m.size())
    val lenBuf = new Array[Byte](4)
    try {
      ByteConverter.int4(lenBuf, 0, m.size())
      baos.write(lenBuf)
      val it = m.entrySet().iterator()
      while (it.hasNext()) {
        val e = it.next()
        val mapKey = e.getKey()
        if (mapKey == null) {
          throw new PSQLException(
            GT.tr("hstore key must not be null"),
            PSQLState.INVALID_PARAMETER_VALUE
          )
        }
        val key = encoding.encode(mapKey.toString())
        ByteConverter.int4(lenBuf, 0, key.length)
        baos.write(lenBuf)
        baos.write(key)

        if (e.getValue() == null) {
          ByteConverter.int4(lenBuf, 0, -1)
          baos.write(lenBuf)
        } else {
          val v = encoding.encode(e.getValue().toString())
          ByteConverter.int4(lenBuf, 0, v.length)
          baos.write(lenBuf)
          baos.write(v)
        }
      }
    } catch {
      case ioe: IOException =>
        throw new PSQLException(
          GT.tr(
            "Invalid character data was found.  This is most likely caused by stored data containing characters that are invalid for the character set the database was created in.  The most common example of this is storing 8bit data in a SQL_ASCII database."
          ),
          PSQLState.DATA_ERROR,
          ioe
        )
    }
    baos.toByteArray()
  }

  def toString(map: JMap[?, ?]): String = {
    if (map.isEmpty()) {
      return ""
    }
    val sb = new java.lang.StringBuilder(map.size() * 8)
    val it = map.entrySet().iterator()
    while (it.hasNext()) {
      val e = it.next()
      appendEscaped(sb, e.getKey())
      sb.append("=>")
      appendEscaped(sb, e.getValue())
      sb.append(", ")
    }
    sb.setLength(sb.length() - 2)
    sb.toString()
  }

  private def appendEscaped(
      sb: java.lang.StringBuilder,
      v: Any | Null
  ): Unit = {
    if (v != null) {
      sb.append('"')
      val s = v.toString()
      var pos = 0
      while (pos < s.length()) {
        val ch = s.charAt(pos)
        if (ch == '"' || ch == '\\') {
          sb.append('\\')
        }
        sb.append(ch)
        pos += 1
      }
      sb.append('"')
    } else {
      sb.append("NULL")
    }
  }

  def fromString(s: String): JMap[String, String | Null] = {
    val m: JMap[String, String | Null] = new HashMap[String, String | Null]()
    var pos = 0
    val sb = new java.lang.StringBuilder()
    while (pos < s.length()) {
      sb.setLength(0)
      val start = s.indexOf('"', pos)
      var end = appendUntilQuote(sb, s, start)
      val key = sb.toString()
      pos = end + 3

      val v: String | Null =
        if (s.charAt(pos) == 'N') {
          pos += 4
          null
        } else {
          sb.setLength(0)
          end = appendUntilQuote(sb, s, pos)
          val value = sb.toString()
          pos = end
          value
        }
      pos += 1
      m.put(key, v)
    }
    m
  }

  private def appendUntilQuote(
      sb: java.lang.StringBuilder,
      s: String,
      pos: Int
  ): Int = {
    var p = pos + 1
    var done = false
    while (!done && p < s.length()) {
      var ch = s.charAt(p)
      if (ch == '"') {
        done = true
      } else {
        if (ch == '\\') {
          p += 1
          ch = s.charAt(p)
        }
        sb.append(ch)
        p += 1
      }
    }
    p
  }
}
