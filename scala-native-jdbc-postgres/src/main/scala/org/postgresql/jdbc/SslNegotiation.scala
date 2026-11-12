/*
 * Copyright (c) 2024, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

enum SslNegotiation(private val v: String) {
  case POSTGRES extends SslNegotiation("postgres")
  case DIRECT extends SslNegotiation("direct")

  def value(): String = v
}

object SslNegotiation {
  def of(mode: String): SslNegotiation = {
    val all = SslNegotiation.values
    var i = 0
    while (i < all.length) {
      if (all(i).v == mode) return all(i)
      i += 1
    }
    POSTGRES
  }
}
