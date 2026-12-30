/*
 * Copyright (c) 2025, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

object PgMessageType {
  // Frontend message types
  final val BIND: Byte = 'B'
  final val CLOSE_REQUEST: Byte = 'C'
  final val DESCRIBE_REQUEST: Byte = 'D'
  final val EXECUTE_REQUEST: Byte = 'E'
  final val FUNCTION_CALL_REQ: Byte = 'F'
  final val FLUSH_REQ: Byte = 'H'
  final val PARSE_REQUEST: Byte = 'P'
  final val QUERY_REQUEST: Byte = 'Q'
  final val SYNC_REQUEST: Byte = 'S'
  final val TERMINATE_REQUEST: Byte = 'X'
  final val COPY_FAIL: Byte = 'f'
  final val GSS_TOKEN_REQUEST: Byte = 'p'
  final val PASSWORD_REQUEST: Byte = 'p'
  final val SASL_RESPONSE: Byte = 'p'
  final val SASL_INITIAL_RESPONSE: Byte = 'p'

  // following 2 are used for describe and close
  final val PORTAL: Byte = 'P'
  final val STATEMENT: Byte = 'S'

  // Backend message types
  final val AUTHENTICATION_RESPONSE: Byte = 'R'
  final val PARAMETER_STATUS_RESPONSE: Byte = 'S'
  final val BACKEND_KEY_DATA_RESPONSE: Byte = 'K'
  final val READY_FOR_QUERY_RESPONSE: Byte = 'Z'
  final val ROW_DESCRIPTION_RESPONSE: Byte = 'T'
  final val DATA_ROW_RESPONSE: Byte = 'D'
  final val COMMAND_COMPLETE_RESPONSE: Byte = 'C'
  final val COPY_OUT_RESPONSE: Byte = 'H'
  final val COPY_BOTH_RESPONSE: Byte = 'W'
  final val COPY_IN_RESPONSE: Byte = 'G'
  final val NEGOTIATE_PROTOCOL_RESPONSE: Byte = 'v'
  final val ERROR_RESPONSE: Byte = 'E'
  final val EMPTY_QUERY_RESPONSE: Byte = 'I'
  final val ASYNCHRONOUS_NOTICE: Byte = 'A'
  final val NOTICE_RESPONSE: Byte = 'N'
  final val PARSE_COMPLETE_RESPONSE: Byte = '1'
  final val BIND_COMPLETE_RESPONSE: Byte = '2'
  final val CLOSE_COMPLETE_RESPONSE: Byte = '3'
  final val NO_DATA_RESPONSE: Byte = 'n'
  final val PORTAL_SUSPENDED_RESPONSE: Byte = 's'
  final val PARAMETER_DESCRIPTION_RESPONSE: Byte = 't'
  final val FUNCTION_CALL_RESPONSE: Byte = 'V'

  // sent by both backend and client
  final val COPY_DONE: Byte = 'c'
  final val COPY_DATA: Byte = 'd'
}
