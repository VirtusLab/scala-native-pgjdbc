/*
 * Copyright (c) 2024, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import scala.util.boundary
import scala.util.boundary.break

enum SslNegotiation(private val _value: String) extends java.lang.Enum[SslNegotiation] {
  case POSTGRES extends SslNegotiation("postgres")
  case DIRECT extends SslNegotiation("direct")

  def value(): String = _value
}

object SslNegotiation {
  def of(mode: String): SslNegotiation = boundary {
    // Scala Native: an index loop, not `for (sslNegotiation <- values)`: a break inside the closure throws
    // boundary.Break, and a throw on Native runs the system unwinder (docs/benchmark-results/2026-11-21-cpu.md).
    val candidates = values
    var idx = 0
    while (idx < candidates.length) {
      val sslNegotiation = candidates(idx)
      if (sslNegotiation._value.equals(mode)) {
        break(sslNegotiation)
      }
      idx += 1
    }
    POSTGRES
  }
}
