/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import org.postgresql.PGStatement

import java.sql.{ResultSet, SQLException, Statement}
import java.util.{List => JList}

/** Driver-internal statement interface. Application code should not use this
  * interface.
  */
trait BaseStatement extends PGStatement with Statement {
  @throws[SQLException]
  def createDriverResultSet(
      fields: Array[Field],
      tuples: JList[Tuple]
  ): ResultSet

  @throws[SQLException]
  def createResultSet(
      originalQuery: Query,
      fields: Array[Field],
      tuples: JList[Tuple],
      cursor: ResultCursor
  ): ResultSet

  @throws[SQLException]
  def executeWithFlags(sql: String, flags: Int): Boolean

  @throws[SQLException]
  def executeWithFlags(cachedQuery: CachedQuery, flags: Int): Boolean

  @throws[SQLException]
  def executeWithFlags(flags: Int): Boolean
}
