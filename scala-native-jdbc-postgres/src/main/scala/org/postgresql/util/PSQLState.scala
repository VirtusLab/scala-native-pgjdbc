/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

enum PSQLState(private val state: String) extends java.lang.Enum[PSQLState] {

  case UNKNOWN_STATE extends PSQLState("")
  case TOO_MANY_RESULTS extends PSQLState("0100E")
  case NO_DATA extends PSQLState("02000")
  case INVALID_PARAMETER_TYPE extends PSQLState("07006")
  case CONNECTION_UNABLE_TO_CONNECT extends PSQLState("08001")
  case CONNECTION_DOES_NOT_EXIST extends PSQLState("08003")
  case CONNECTION_REJECTED extends PSQLState("08004")
  case CONNECTION_FAILURE extends PSQLState("08006")
  case CONNECTION_FAILURE_DURING_TRANSACTION extends PSQLState("08007")
  case PROTOCOL_VIOLATION extends PSQLState("08P01")
  case COMMUNICATION_ERROR extends PSQLState("08S01")
  case NOT_IMPLEMENTED extends PSQLState("0A000")
  case DATA_ERROR extends PSQLState("22000")
  case STRING_DATA_RIGHT_TRUNCATION extends PSQLState("22001")
  case NUMERIC_VALUE_OUT_OF_RANGE extends PSQLState("22003")
  case BAD_DATETIME_FORMAT extends PSQLState("22007")
  case DATETIME_OVERFLOW extends PSQLState("22008")
  case DIVISION_BY_ZERO extends PSQLState("22012")
  case MOST_SPECIFIC_TYPE_DOES_NOT_MATCH extends PSQLState("2200G")
  case INVALID_PARAMETER_VALUE extends PSQLState("22023")
  case NOT_NULL_VIOLATION extends PSQLState("23502")
  case FOREIGN_KEY_VIOLATION extends PSQLState("23503")
  case UNIQUE_VIOLATION extends PSQLState("23505")
  case CHECK_VIOLATION extends PSQLState("23514")
  case EXCLUSION_VIOLATION extends PSQLState("23P01")
  case INVALID_CURSOR_STATE extends PSQLState("24000")
  case TRANSACTION_STATE_INVALID extends PSQLState("25000")
  case ACTIVE_SQL_TRANSACTION extends PSQLState("25001")
  case NO_ACTIVE_SQL_TRANSACTION extends PSQLState("25P01")
  case IN_FAILED_SQL_TRANSACTION extends PSQLState("25P02")
  case INVALID_SQL_STATEMENT_NAME extends PSQLState("26000")
  case INVALID_AUTHORIZATION_SPECIFICATION extends PSQLState("28000")
  case INVALID_PASSWORD extends PSQLState("28P01")
  case INVALID_TRANSACTION_TERMINATION extends PSQLState("2D000")
  case STATEMENT_NOT_ALLOWED_IN_FUNCTION_CALL extends PSQLState("2F003")
  case INVALID_SAVEPOINT_SPECIFICATION extends PSQLState("3B000")
  case SERIALIZATION_FAILURE extends PSQLState("40001")
  case DEADLOCK_DETECTED extends PSQLState("40P01")
  case SYNTAX_ERROR extends PSQLState("42601")
  case UNDEFINED_COLUMN extends PSQLState("42703")
  case UNDEFINED_OBJECT extends PSQLState("42704")
  case WRONG_OBJECT_TYPE extends PSQLState("42809")
  case NUMERIC_CONSTANT_OUT_OF_RANGE extends PSQLState("42820")
  case DATA_TYPE_MISMATCH extends PSQLState("42821")
  case UNDEFINED_FUNCTION extends PSQLState("42883")
  case INVALID_NAME extends PSQLState("42602")
  case DATATYPE_MISMATCH extends PSQLState("42804")
  case CANNOT_COERCE extends PSQLState("42846")
  case UNDEFINED_TABLE extends PSQLState("42P01")
  case OUT_OF_MEMORY extends PSQLState("53200")
  case OBJECT_NOT_IN_STATE extends PSQLState("55000")
  case OBJECT_IN_USE extends PSQLState("55006")
  case QUERY_CANCELED extends PSQLState("57014")
  case SYSTEM_ERROR extends PSQLState("60000")
  case IO_ERROR extends PSQLState("58030")
  case UNEXPECTED_ERROR extends PSQLState("99999")

  def getState(): String = state
}

object PSQLState {
  def isConnectionError(psqlState: String): Boolean = {
    PSQLState.CONNECTION_UNABLE_TO_CONNECT.getState() == psqlState ||
    PSQLState.CONNECTION_DOES_NOT_EXIST.getState() == psqlState ||
    PSQLState.CONNECTION_REJECTED.getState() == psqlState ||
    PSQLState.CONNECTION_FAILURE.getState() == psqlState ||
    PSQLState.CONNECTION_FAILURE_DURING_TRANSACTION.getState() == psqlState
  }
}
