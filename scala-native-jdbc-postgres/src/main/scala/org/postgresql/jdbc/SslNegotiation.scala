/*
 * Copyright (c) 2024, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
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
    for (sslNegotiation <- values) {
      if (sslNegotiation._value.equals(mode)) {
        break(sslNegotiation)
      }
    }
    POSTGRES
  }
}
