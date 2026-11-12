/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.core.BaseConnection

import java.sql.ParameterMetaData

/** PostgreSQL JDBC ParameterMetaData implementation.
  *
  * Wave 5.7f Phase A skeleton. Mirrors vendor constructor from
  * `vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql/jdbc/PgParameterMetaData.java`.
  *
  * Kept `abstract` in Phase A — Phase D ports the real logic.
  */
abstract class PgParameterMetaData(
    val connection: BaseConnection,
    val oids: Array[Int]
) extends ParameterMetaData
