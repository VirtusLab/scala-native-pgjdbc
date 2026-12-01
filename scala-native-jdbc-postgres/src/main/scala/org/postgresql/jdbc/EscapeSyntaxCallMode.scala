/*
 * Copyright (c) 2019, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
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
    // Scala Native: an index loop, not `for (escapeSyntaxCallMode <- values)`: a break inside the closure throws
    // boundary.Break, and a throw on Native runs the system unwinder (docs/benchmark-results/2026-11-21-cpu.md).
    val candidates = values
    var idx = 0
    while (idx < candidates.length) {
      val escapeSyntaxCallMode = candidates(idx)
      if (escapeSyntaxCallMode._value.equals(mode)) {
        break(escapeSyntaxCallMode)
      }
      idx += 1
    }
    SELECT
  }
}
