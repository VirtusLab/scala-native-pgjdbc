/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import java.sql.CallableStatement

/** PostgreSQL JDBC CallableStatement implementation.
  *
  * Wave 5.7f Phase A skeleton. Mirrors vendor constructor from
  * `vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql/jdbc/PgCallableStatement.java`.
  *
  * Kept `abstract` in Phase A; Phase D ports the real out-parameter logic.
  */
abstract class PgCallableStatement(
    connection: PgConnection,
    sql: String,
    rsType: Int,
    rsConcurrency: Int,
    rsHoldability: Int
) extends PgPreparedStatement(
      connection,
      sql,
      rsType,
      rsConcurrency,
      rsHoldability
    )
    with CallableStatement
