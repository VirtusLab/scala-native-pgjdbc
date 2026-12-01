/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

import java.sql.SqlExceptionConstruction as C

/** A database access warning. Warnings are chained like exceptions: `getNextWarning`/`setNextWarning` are the
  * `getNextException`/`setNextException` chain, as in the JDK. Same constructors as the JDK class, each with the
  * JDK's cause handling and one-line `DriverManager` trace (`SqlExceptionConstruction`).
  */
class SQLWarning private[sql] (
    reason: String,
    sqlState: String,
    vendorCode: Int,
    cause: Throwable,
    construction: Int
) extends SQLException(reason, sqlState, vendorCode, cause, construction & C.WithCause) {

  def this(reason: String, sqlState: String, vendorCode: Int) = this(reason, sqlState, vendorCode, null, C.WarningVendor)
  def this(reason: String, sqlState: String) = this(reason, sqlState, 0, null, C.WarningState)
  def this(reason: String) = this(reason, null, 0, null, C.WarningReason)
  def this() = this(null, null, 0, null, C.WarningNone)
  def this(cause: Throwable) = this(C.messageOf(cause), null, 0, cause, C.WarningCause | C.WithCause)
  def this(reason: String, cause: Throwable) = this(reason, null, 0, cause, C.WarningReasonCause | C.WithCause)
  def this(reason: String, sqlState: String, cause: Throwable) =
    this(reason, sqlState, 0, cause, C.WarningState | C.WithCause)
  def this(reason: String, sqlState: String, vendorCode: Int, cause: Throwable) =
    this(reason, sqlState, vendorCode, cause, C.WarningVendor | C.WithCause)

  C.traceWarning(reason, sqlState, vendorCode, construction)

  /** Retrieves the next warning of the chain; throws `Error` if the chain holds an exception that is not a warning. */
  def getNextWarning(): SQLWarning =
    getNextException() match {
      case null          => null
      case w: SQLWarning => w
      case _             => throw new Error("SQLWarning chain holds value that is not a SQLWarning")
    }

  /** Adds a warning to the end of the chain. */
  def setNextWarning(w: SQLWarning): Unit = setNextException(w)
}
