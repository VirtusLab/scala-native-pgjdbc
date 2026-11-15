/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import java.sql.SQLWarning

class PSQLWarning(err: ServerErrorMessage)
    extends SQLWarning(err.toString(), err.getSQLState()) {

  private val serverError: ServerErrorMessage = err

  override def getMessage(): String | Null =
    serverError.getMessage()

  def getServerErrorMessage(): ServerErrorMessage =
    serverError
}
