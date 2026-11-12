/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import java.sql.SQLException

class PSQLException(
    msg: String | Null,
    sqlState: String | Null,
    cause: Throwable | Null
) extends SQLException(msg, sqlState, cause) {

  private var serverError: ServerErrorMessage | Null = null

  def this(msg: String | Null, state: PSQLState | Null, cause: Throwable) =
    this(msg, if (state == null) null else state.getState(), cause)

  def this(msg: String | Null, state: PSQLState | Null) =
    this(msg, if (state == null) null else state.getState(), null)

  def this(serverError: ServerErrorMessage, detail: Boolean) = {
    this(
      if (detail) serverError.toString()
      else serverError.getNonSensitiveErrorMessage(),
      serverError.getSQLState(),
      null
    )
    this.serverError = serverError
  }

  def this(serverError: ServerErrorMessage) =
    this(serverError, true)

  def getServerErrorMessage(): ServerErrorMessage | Null = serverError
}
