/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.core.Utils
import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.sql.{SQLException, Savepoint}

/** Wave 5.7f Phase C port of
  * `vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql/jdbc/PSQLSavepoint.java`.
  */
class PSQLSavepoint private (
    private var isValidFlag: Boolean,
    private val isNamed: Boolean,
    private var id: Int,
    private var name: String | Null
) extends Savepoint {

  def this(id: Int) = this(true, false, id, null)

  def this(name: String) = this(true, true, 0, name)

  @throws[SQLException]
  override def getSavepointId(): Int = {
    if (!isValidFlag) {
      throw new PSQLException(
        GT.tr("Cannot reference a savepoint after it has been released."),
        PSQLState.INVALID_SAVEPOINT_SPECIFICATION
      )
    }
    if (isNamed) {
      throw new PSQLException(
        GT.tr("Cannot retrieve the id of a named savepoint."),
        PSQLState.WRONG_OBJECT_TYPE
      )
    }
    id
  }

  @throws[SQLException]
  override def getSavepointName(): String = {
    if (!isValidFlag) {
      throw new PSQLException(
        GT.tr("Cannot reference a savepoint after it has been released."),
        PSQLState.INVALID_SAVEPOINT_SPECIFICATION
      )
    }
    if (!isNamed || name == null) {
      throw new PSQLException(
        GT.tr("Cannot retrieve the name of an unnamed savepoint."),
        PSQLState.WRONG_OBJECT_TYPE
      )
    }
    name.nn
  }

  def invalidate(): Unit = {
    isValidFlag = false
  }

  @throws[SQLException]
  def getPGName(): String = {
    if (!isValidFlag) {
      throw new PSQLException(
        GT.tr("Cannot reference a savepoint after it has been released."),
        PSQLState.INVALID_SAVEPOINT_SPECIFICATION
      )
    }
    if (isNamed && name != null) {
      Utils.escapeIdentifier(null, name.nn).toString()
    } else {
      "JDBC_SAVEPOINT_" + id
    }
  }
}
