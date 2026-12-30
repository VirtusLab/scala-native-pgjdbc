/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.PGStatement

import java.sql.{ResultSet, SQLException, Statement}
import java.util.{List => JList}

/** Driver-internal statement interface. Application code should not use this
  * interface.
  */
trait BaseStatement extends PGStatement with Statement {

  /** Create a synthetic resultset from data provided by the driver.
    *
    * @param fields the column metadata for the resultset
    * @param tuples the resultset data
    * @return the new ResultSet
    * @throws SQLException if something goes wrong
    */
  @throws[SQLException]
  def createDriverResultSet(
      fields: Array[Field],
      tuples: JList[Tuple]
  ): ResultSet

  /** Create a resultset from data retrieved from the server.
    *
    * @param originalQuery the query that generated this resultset; used when dealing with updateable
    *        resultsets
    * @param fields the column metadata for the resultset
    * @param tuples the resultset data
    * @param cursor the cursor to use to retrieve more data from the server; if null, no additional
    *        data is present.
    * @return the new ResultSet
    * @throws SQLException if something goes wrong
    */
  // Scala: originalQuery and cursor are typed `| Null` here because the implementation
  // (PgStatement.createResultSet) declares them @Nullable and callers pass null
  // (createDriverResultSet); a Scala override must keep the trait's parameter types.
  @throws[SQLException]
  def createResultSet(
      originalQuery: Query | Null,
      fields: Array[Field],
      tuples: JList[Tuple],
      cursor: ResultCursor | Null
  ): ResultSet

  /** Execute a query, passing additional query flags.
    *
    * @param sql the query to execute (JDBC-style query)
    * @param flags additional {@link QueryExecutor} flags for execution; these are bitwise-ORed into
    *        the default flags.
    * @return true if there is a result set
    * @throws SQLException if something goes wrong.
    */
  @throws[SQLException]
  def executeWithFlags(sql: String, flags: Int): Boolean

  /** Execute a query, passing additional query flags.
    *
    * @param cachedQuery the query to execute (native to PostgreSQL)
    * @param flags additional {@link QueryExecutor} flags for execution; these are bitwise-ORed into
    *        the default flags.
    * @return true if there is a result set
    * @throws SQLException if something goes wrong.
    */
  @throws[SQLException]
  def executeWithFlags(cachedQuery: CachedQuery, flags: Int): Boolean

  /** Execute a prepared query, passing additional query flags.
    *
    * @param flags additional {@link QueryExecutor} flags for execution; these are bitwise-ORed into
    *        the default flags.
    * @return true if there is a result set
    * @throws SQLException if something goes wrong.
    */
  @throws[SQLException]
  def executeWithFlags(flags: Int): Boolean
}
