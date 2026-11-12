/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import java.sql.DatabaseMetaData

/** PostgreSQL JDBC DatabaseMetaData implementation.
  *
  * Wave 5.7f Phase A skeleton. Mirrors vendor constructor from
  * `vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql/jdbc/PgDatabaseMetaData.java`.
  *
  * Kept `abstract` in Phase A — Phase G ports the ~200 catalog queries.
  */
abstract class PgDatabaseMetaData(val connection: PgConnection)
    extends DatabaseMetaData
