/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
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

enum SslMode(val value: String) extends java.lang.Enum[SslMode] {

  /** Do not use encrypted connections.
    */
  case DISABLE extends SslMode("disable")

  /** Start with non-encrypted connection, then try encrypted one.
    */
  case ALLOW extends SslMode("allow")

  /** Start with encrypted connection, fallback to non-encrypted (default).
    */
  case PREFER extends SslMode("prefer")

  /** Ensure connection is encrypted.
    */
  case REQUIRE extends SslMode("require")

  /** Ensure connection is encrypted, and client trusts server certificate.
    */
  case VERIFY_CA extends SslMode("verify-ca")

  /** Ensure connection is encrypted, client trusts server certificate, and server hostname matches
    * the one listed in the server certificate.
    */
  case VERIFY_FULL extends SslMode("verify-full")

  def requireEncryption(): Boolean = this.compareTo(REQUIRE) >= 0

  def verifyCertificate(): Boolean = this == VERIFY_CA || this == VERIFY_FULL

  def verifyPeerName(): Boolean = this == VERIFY_FULL
}

object SslMode {
  val VALUES: Array[SslMode] = values

  @throws[PSQLException]
  def of(info: Properties): SslMode = boundary {
    val sslmode = PGProperty.SSL_MODE.getOrDefault(info)
    // If sslmode is not set, fallback to ssl parameter
    if (sslmode == null) {
      if (PGProperty.SSL.getBoolean(info) || "".equals(PGProperty.SSL.getOrDefault(info))) {
        break(VERIFY_FULL)
      }
      break(PREFER)
    }

    // Scala Native: an index loop, not `for (sslMode <- VALUES)`: a break inside the closure throws
    // boundary.Break, and a throw on Native runs the system unwinder (docs/benchmark-results/2026-11-21-cpu.md).
    val candidates = VALUES
    var idx = 0
    while (idx < candidates.length) {
      val sslMode = candidates(idx)
      if (sslMode.value.equalsIgnoreCase(sslmode)) {
        break(sslMode)
      }
      idx += 1
    }
    throw new PSQLException(
      GT.tr("Invalid sslmode value: {0}", sslmode),
      PSQLState.CONNECTION_UNABLE_TO_CONNECT
    )
  }
}
