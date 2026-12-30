/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.PGProperty
import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.util.Properties

import scala.util.boundary
import scala.util.boundary.break

enum GSSEncMode(val value: String) extends java.lang.Enum[GSSEncMode] {

  /** Do not use encrypted connections.
    */
  case DISABLE extends GSSEncMode("disable")

  /** Start with non-encrypted connection, then try encrypted one.
    */
  case ALLOW extends GSSEncMode("allow")

  /** Start with encrypted connection, fallback to non-encrypted (default).
    */
  case PREFER extends GSSEncMode("prefer")

  /** Ensure connection is encrypted.
    */
  case REQUIRE extends GSSEncMode("require")

  def requireEncryption(): Boolean = this.compareTo(REQUIRE) >= 0
}

object GSSEncMode {
  private val VALUES: Array[GSSEncMode] = values

  @throws[PSQLException]
  def of(info: Properties): GSSEncMode = boundary {
    val gssEncMode = PGProperty.GSS_ENC_MODE.getOrDefault(info)
    // If gssEncMode is not set, fallback to allow
    if (gssEncMode == null) {
      break(ALLOW)
    }

    // Scala Native: an index loop, not `for (mode <- VALUES)`: a break inside the closure throws
    // boundary.Break, and a throw on Native runs the system unwinder (docs/benchmark-results/2026-11-21-cpu.md).
    val candidates = VALUES
    var idx = 0
    while (idx < candidates.length) {
      val mode = candidates(idx)
      if (mode.value.equalsIgnoreCase(gssEncMode)) {
        break(mode)
      }
      idx += 1
    }
    throw new PSQLException(
      GT.tr("Invalid gssEncMode value: {0}", gssEncMode),
      PSQLState.CONNECTION_UNABLE_TO_CONNECT
    )
  }
}
