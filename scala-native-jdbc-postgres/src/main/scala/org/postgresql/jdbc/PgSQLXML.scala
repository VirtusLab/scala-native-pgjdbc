/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.core.BaseConnection

import java.sql.SQLXML

/** PostgreSQL JDBC SQLXML implementation.
  *
  * Wave 5.7f Phase A skeleton. Mirrors vendor constructor from
  * `vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql/jdbc/PgSQLXML.java`.
  *
  * Kept `abstract` in Phase A — Phase F ports the real XML streaming logic.
  */
abstract class PgSQLXML protected (
    val conn: BaseConnection,
    var data: String | Null,
    var initialized: Boolean
) extends SQLXML {

  def this(conn: BaseConnection) = this(conn, null, false)
  def this(conn: BaseConnection, data: String | Null) = this(conn, data, true)
}
