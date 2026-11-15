/*
 * Copyright (c) 2019, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import scala.util.boundary
import scala.util.boundary.break

/** Specifies whether a SELECT/CALL statement is used for the underlying SQL for JDBC escape call syntax: 'select' means to
  * always use SELECT, 'callIfNoReturn' means to use CALL if there is no return parameter (otherwise use SELECT), and 'call' means
  * to always use CALL.
  *
  * @see org.postgresql.PGProperty#ESCAPE_SYNTAX_CALL_MODE
  */
enum EscapeSyntaxCallMode(private val _value: String) extends java.lang.Enum[EscapeSyntaxCallMode] {
  case SELECT extends EscapeSyntaxCallMode("select")
  case CALL_IF_NO_RETURN extends EscapeSyntaxCallMode("callIfNoReturn")
  case CALL extends EscapeSyntaxCallMode("call")

  def value(): String = _value
}

object EscapeSyntaxCallMode {
  def of(mode: String): EscapeSyntaxCallMode = boundary {
    for (escapeSyntaxCallMode <- values) {
      if (escapeSyntaxCallMode._value.equals(mode)) {
        break(escapeSyntaxCallMode)
      }
    }
    SELECT
  }
}
