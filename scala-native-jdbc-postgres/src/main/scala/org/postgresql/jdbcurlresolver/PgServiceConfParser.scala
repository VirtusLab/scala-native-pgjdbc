/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbcurlresolver

import java.util.Properties

/** Parses pg_service.conf files to resolve connection properties. TODO: Full
  * implementation. libpq handles pg_service.conf natively, but this is needed
  * for JDBC URL resolution on the Java side.
  */
object PgServiceConfParser {
  def getServiceProperties(serviceName: String): Properties | Null = {
    // TODO: implement pg_service.conf parsing
    null
  }
}
