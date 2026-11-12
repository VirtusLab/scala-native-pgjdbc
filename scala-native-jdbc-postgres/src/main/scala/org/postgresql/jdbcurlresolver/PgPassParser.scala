/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbcurlresolver

/** Parses .pgpass files to resolve passwords. TODO: Full implementation. libpq
  * handles pgpass natively via PQconnectdb, but this is needed for JDBC URL
  * resolution on the Java side.
  */
object PgPassParser {
  def getPassword(
      hostname: String | Null,
      port: String | Null,
      database: String | Null,
      user: String | Null
  ): String | Null = {
    // TODO: implement pgpass parsing
    null
  }
}
