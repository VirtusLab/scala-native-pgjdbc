/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

import java.sql.SqlExceptionConstruction as C
import java.util

/** Thrown when one or more client info properties could not be set on a `Connection`; `getFailedProperties` names
  * them with the reason. Same constructors as the JDK class: those with a cause write the `DriverManager` trace
  * first and set the cause afterwards (`initCause`, even when null), as the JDK does.
  */
class SQLClientInfoException private (
    reason: String,
    sqlState: String,
    vendorCode: Int,
    failedProperties: util.Map[String, ClientInfoStatus],
    cause: Throwable,
    construction: Int
) extends SQLException(reason, sqlState, vendorCode, null, construction) {

  if ((construction & C.LateCause) != 0) {
    initCause(cause)
  }

  def this() = this(null, null, 0, null, null, C.Plain)
  def this(failedProperties: util.Map[String, ClientInfoStatus]) =
    this(null, null, 0, failedProperties, null, C.Plain)
  def this(failedProperties: util.Map[String, ClientInfoStatus], cause: Throwable) =
    this(C.messageOf(cause), null, 0, failedProperties, cause, C.Plain | C.LateCause)
  def this(reason: String, failedProperties: util.Map[String, ClientInfoStatus]) =
    this(reason, null, 0, failedProperties, null, C.Plain)
  def this(reason: String, failedProperties: util.Map[String, ClientInfoStatus], cause: Throwable) =
    this(reason, null, 0, failedProperties, cause, C.Plain | C.LateCause)
  def this(reason: String, sqlState: String, failedProperties: util.Map[String, ClientInfoStatus]) =
    this(reason, sqlState, 0, failedProperties, null, C.StateAfter)
  def this(
      reason: String,
      sqlState: String,
      failedProperties: util.Map[String, ClientInfoStatus],
      cause: Throwable
  ) = this(reason, sqlState, 0, failedProperties, cause, C.StateAfter | C.LateCause)
  def this(
      reason: String,
      sqlState: String,
      vendorCode: Int,
      failedProperties: util.Map[String, ClientInfoStatus]
  ) = this(reason, sqlState, vendorCode, failedProperties, null, C.VendorBefore)
  def this(
      reason: String,
      sqlState: String,
      vendorCode: Int,
      failedProperties: util.Map[String, ClientInfoStatus],
      cause: Throwable
  ) = this(reason, sqlState, vendorCode, failedProperties, cause, C.VendorBefore | C.LateCause)

  def getFailedProperties(): util.Map[String, ClientInfoStatus] =
    failedProperties
}
