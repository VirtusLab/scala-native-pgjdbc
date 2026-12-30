/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.util.{GT, PSQLException, PSQLState}

/** Parses `oid` and `rows` from a `CommandComplete (B)` message (end of
  * Execute).
  */
final class CommandCompleteParser() {
  private var oid: Long = 0L
  private var rows: Long = 0L

  def getOid(): Long = oid

  def getRows(): Long = rows

  private[core] def set(oid: Long, rows: Long): Unit = {
    this.oid = oid
    this.rows = rows
  }

  /** Parses `CommandComplete (B)` message. Status is in the format of "COMMAND
    * OID ROWS" where both 'OID' and 'ROWS' are optional and COMMAND can have
    * spaces within it, like CREATE TABLE.
    *
    * @param status
    *   COMMAND OID ROWS message
    * @throws PSQLException
    *   in case the status cannot be parsed
    */
  @throws[PSQLException]
  def parse(status: String): Unit = {
    // Assumption: command neither starts nor ends with a digit
    if (!Parser.isDigitAt(status, status.length() - 1)) {
      // For CALL statements, JDBC requires an update count of -1
      set(0, if ("CALL".equals(status)) -1 else 0)
    } else {
      // Scan backwards, while searching for a maximum of two number groups
      //   COMMAND OID ROWS
      //   COMMAND ROWS
      var oid: Long = 0
      var rows: Long = 0
      try {
        val lastSpace = status.lastIndexOf(' ')
        // Status ends with a digit => it is ROWS
        if (Parser.isDigitAt(status, lastSpace + 1)) {
          rows = Parser.parseLong(status, lastSpace + 1, status.length())

          if (Parser.isDigitAt(status, lastSpace - 1)) {
            val penultimateSpace = status.lastIndexOf(' ', lastSpace - 1)
            if (Parser.isDigitAt(status, penultimateSpace + 1)) {
              oid = Parser.parseLong(status, penultimateSpace + 1, lastSpace)
            }
          }
        }
      } catch {
        case e: NumberFormatException =>
          // This should only occur if the oid or rows are out of 0..Long.MAX_VALUE range
          throw new PSQLException(
            GT.tr(
              "Unable to parse the count in command completion tag: {0}.",
              status
            ),
            PSQLState.CONNECTION_FAILURE,
            e
          )
      }
      set(oid, rows)
    }
  }

  override def toString(): String =
    "CommandStatus{" +
      "oid=" + oid +
      ", rows=" + rows +
      '}'

  override def equals(o: Any): Boolean = {
    if (this.eq(o.asInstanceOf[AnyRef])) {
      true
    } else if (o == null || getClass() != o.getClass()) {
      false
    } else {
      val that = o.asInstanceOf[CommandCompleteParser]
      if (oid != that.oid) {
        false
      } else {
        rows == that.rows
      }
    }
  }

  override def hashCode(): Int = {
    var result = (oid ^ (oid >>> 32)).toInt
    result = 31 * result + (rows ^ (rows >>> 32)).toInt
    result
  }
}
