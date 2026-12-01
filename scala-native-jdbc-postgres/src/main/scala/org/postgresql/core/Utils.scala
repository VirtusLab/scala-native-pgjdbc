/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.util.{GT, PGbytea, PSQLException, PSQLState}

import java.io.IOException
import java.lang.StringBuilder
import java.sql.SQLException

/** Collection of utilities used by the protocol-level code.
  */
object Utils {

  def toHexString(data: Array[Byte]): String = {
    val sb = new StringBuilder(data.length * 2)
    PGbytea.appendHexString(sb, data, 0, data.length)
    sb.toString()
  }

  @throws[SQLException]
  def escapeLiteral(
      sbuf: StringBuilder | Null,
      value: String,
      standardConformingStrings: Boolean
  ): StringBuilder = {
    val sb = if (sbuf == null) {
      new StringBuilder((value.length() + 10) / 10 * 11)
    } else sbuf
    doAppendEscapedLiteral(sb, value, standardConformingStrings)
    sb
  }

  private def doAppendEscapedLiteral(
      sbuf: StringBuilder,
      value: String,
      standardConformingStrings: Boolean
  ): Unit = {
    try {
      if (standardConformingStrings) {
        var i = 0
        while (i < value.length()) {
          val ch = value.charAt(i)
          if (ch == '\u0000') {
            throw new PSQLException(
              GT.tr("Zero bytes may not occur in string parameters."),
              PSQLState.INVALID_PARAMETER_VALUE
            )
          }
          if (ch == '\'') {
            sbuf.append('\'')
          }
          sbuf.append(ch)
          i += 1
        }
      } else {
        var i = 0
        while (i < value.length()) {
          val ch = value.charAt(i)
          if (ch == '\u0000') {
            throw new PSQLException(
              GT.tr("Zero bytes may not occur in string parameters."),
              PSQLState.INVALID_PARAMETER_VALUE
            )
          }
          if (ch == '\\' || ch == '\'') {
            sbuf.append(ch)
          }
          sbuf.append(ch)
          i += 1
        }
      }
    } catch {
      case e: IOException =>
        throw new PSQLException(
          GT.tr("No IOException expected from StringBuffer or StringBuilder"),
          PSQLState.UNEXPECTED_ERROR,
          e
        )
    }
  }

  @throws[SQLException]
  def escapeIdentifier(
      sbuf: StringBuilder | Null,
      value: String
  ): StringBuilder = {
    val sb = if (sbuf == null) {
      new StringBuilder(2 + (value.length() + 10) / 10 * 11)
    } else sbuf
    doAppendEscapedIdentifier(sb, value)
    sb
  }

  private def doAppendEscapedIdentifier(
      sbuf: StringBuilder,
      value: String
  ): Unit = {
    try {
      sbuf.append('"')
      var i = 0
      while (i < value.length()) {
        val ch = value.charAt(i)
        if (ch == '\u0000') {
          throw new PSQLException(
            GT.tr("Zero bytes may not occur in identifiers."),
            PSQLState.INVALID_PARAMETER_VALUE
          )
        }
        if (ch == '"') {
          sbuf.append(ch)
        }
        sbuf.append(ch)
        i += 1
      }
      sbuf.append('"')
    } catch {
      case e: IOException =>
        throw new PSQLException(
          GT.tr("No IOException expected from StringBuffer or StringBuilder"),
          PSQLState.UNEXPECTED_ERROR,
          e
        )
    }
  }

  def parseServerVersionStr(serverVersion: String | Null): Int =
    ServerVersion.parseServerVersionStr(serverVersion)
}
