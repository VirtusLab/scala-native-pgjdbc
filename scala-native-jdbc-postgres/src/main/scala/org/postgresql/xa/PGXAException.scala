/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.xa

import javax.transaction.xa.XAException

/** A convenience subclass of `XAException` which makes it easy to create an
  * instance of `XAException` with a human-readable message, a `Throwable`
  * cause, and an XA error code.
  */
class PGXAException private[xa] (message: String | Null)
    extends XAException(message) {

  private[xa] def this(message: String | Null, errorCode: Int) = {
    this(message)
    this.errorCode = errorCode
  }

  private[xa] def this(
      message: String | Null,
      cause: Throwable,
      errorCode: Int
  ) = {
    this(message)
    initCause(cause)
    this.errorCode = errorCode
  }

  private[xa] def this(cause: Throwable, errorCode: Int) = {
    this(null: String | Null)
    initCause(cause)
    this.errorCode = errorCode
  }
}
