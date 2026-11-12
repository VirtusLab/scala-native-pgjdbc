/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.core.CachedQuery

import java.sql.PreparedStatement

/** PostgreSQL JDBC PreparedStatement implementation.
  *
  * Wave 5.7f Phase A skeleton. Mirrors vendor's two-constructor pattern from
  * `vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql/jdbc/PgPreparedStatement.java`.
  *
  * Kept `abstract` in Phase A; Phase D ports the real parameter-binding logic.
  */
abstract class PgPreparedStatement(
    connection: PgConnection,
    val preparedQuery: CachedQuery | Null,
    rsType: Int,
    rsConcurrency: Int,
    rsHoldability: Int
) extends PgStatement(connection, rsType, rsConcurrency, rsHoldability)
    with PreparedStatement {

  def this(
      connection: PgConnection,
      sql: String,
      rsType: Int,
      rsConcurrency: Int,
      rsHoldability: Int
  ) = this(
    connection,
    null.asInstanceOf[CachedQuery | Null],
    rsType,
    rsConcurrency,
    rsHoldability
  )
}
