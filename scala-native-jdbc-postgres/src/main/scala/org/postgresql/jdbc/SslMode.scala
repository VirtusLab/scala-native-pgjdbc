/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.PGProperty
import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.util.Properties

enum SslMode(val value: String) {
  case DISABLE extends SslMode("disable")
  case ALLOW extends SslMode("allow")
  case PREFER extends SslMode("prefer")
  case REQUIRE extends SslMode("require")
  case VERIFY_CA extends SslMode("verify-ca")
  case VERIFY_FULL extends SslMode("verify-full")

  def requireEncryption(): Boolean = this.ordinal >= REQUIRE.ordinal
  def verifyCertificate(): Boolean = this == VERIFY_CA || this == VERIFY_FULL
  def verifyPeerName(): Boolean = this == VERIFY_FULL
}

object SslMode {
  val VALUES: Array[SslMode] = SslMode.values

  @throws[PSQLException]
  def of(info: Properties): SslMode = {
    val sslmode = PGProperty.SSL_MODE.getOrDefault(info)
    if (sslmode == null) {
      if (
        PGProperty.SSL
          .getBoolean(info) || "" == PGProperty.SSL.getOrDefault(info)
      ) {
        return VERIFY_FULL
      }
      return PREFER
    }
    var i = 0
    while (i < VALUES.length) {
      if (VALUES(i).value.equalsIgnoreCase(sslmode)) return VALUES(i)
      i += 1
    }
    throw new PSQLException(
      GT.tr("Invalid sslmode value: {0}", sslmode.asInstanceOf[AnyRef]),
      PSQLState.CONNECTION_UNABLE_TO_CONNECT
    )
  }
}
