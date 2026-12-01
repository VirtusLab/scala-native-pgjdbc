/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

import java.sql.SqlExceptionConstruction as C

/** Thrown when SQLState class `23`: an integrity constraint (foreign key, primary key or unique key) was violated. Same constructors as the JDK class, each behaving like the `SQLException` constructor of the
  * same shape.
  */
class SQLIntegrityConstraintViolationException private[sql] (reason: String, sqlState: String, vendorCode: Int, cause: Throwable, construction: Int)
    extends SQLNonTransientException(reason, sqlState, vendorCode, cause, construction) {
  def this() = this(null, null, 0, null, C.Plain)
  def this(reason: String) = this(reason, null, 0, null, C.Plain)
  def this(reason: String, sqlState: String) = this(reason, sqlState, 0, null, C.StateAfter)
  def this(reason: String, sqlState: String, vendorCode: Int) = this(reason, sqlState, vendorCode, null, C.VendorBefore)
  def this(cause: Throwable) = this(C.messageOf(cause), null, 0, cause, C.Plain | C.WithCause)
  def this(reason: String, cause: Throwable) = this(reason, null, 0, cause, C.Plain | C.WithCause)
  def this(reason: String, sqlState: String, cause: Throwable) =
    this(reason, sqlState, 0, cause, C.CauseStateAfter | C.WithCause)
  def this(reason: String, sqlState: String, vendorCode: Int, cause: Throwable) =
    this(reason, sqlState, vendorCode, cause, C.VendorBefore | C.WithCause)
}
