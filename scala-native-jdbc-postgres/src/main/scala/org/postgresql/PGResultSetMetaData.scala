/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql

import org.postgresql.core.Field

import java.sql.SQLException

/** Interface exposing PostgreSQL-specific result-set metadata.
  *
  * Ports
  * `vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql/PGResultSetMetaData.java`.
  */
trait PGResultSetMetaData {

  /** Returns the underlying column name of a query result, or "" if it is
    * unable to be determined.
    */
  @throws[SQLException]
  def getBaseColumnName(column: Int): String

  /** Returns the underlying table name of query result, or "" if it is unable
    * to be determined.
    */
  @throws[SQLException]
  def getBaseTableName(column: Int): String

  /** Returns the underlying schema name of query result, or "" if it is unable
    * to be determined.
    */
  @throws[SQLException]
  def getBaseSchemaName(column: Int): String

  /** Returns 0 if column data format is TEXT, or 1 if BINARY.
    *
    * @see
    *   Field#BINARY_FORMAT
    * @see
    *   Field#TEXT_FORMAT
    */
  @throws[SQLException]
  def getFormat(column: Int): Int
}
