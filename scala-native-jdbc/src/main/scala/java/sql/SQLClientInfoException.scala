package java.sql

import java.util

/** Shim with the JDK constructor set (including the cause variants). */
class SQLClientInfoException(
    reason: String,
    sqlState: String,
    vendorCode: Int,
    failedProperties: util.Map[String, ClientInfoStatus],
    cause: Throwable
) extends SQLException(reason, sqlState, vendorCode, cause) {

  def this() = this(null, null, 0, null, null)
  def this(failedProperties: util.Map[String, ClientInfoStatus]) =
    this(null, null, 0, failedProperties, null)
  def this(failedProperties: util.Map[String, ClientInfoStatus], cause: Throwable) =
    this(if (cause != null) cause.toString() else null, null, 0, failedProperties, cause)
  def this(reason: String, failedProperties: util.Map[String, ClientInfoStatus]) =
    this(reason, null, 0, failedProperties, null)
  def this(reason: String, failedProperties: util.Map[String, ClientInfoStatus], cause: Throwable) =
    this(reason, null, 0, failedProperties, cause)
  def this(reason: String, sqlState: String, failedProperties: util.Map[String, ClientInfoStatus]) =
    this(reason, sqlState, 0, failedProperties, null)
  def this(
      reason: String,
      sqlState: String,
      failedProperties: util.Map[String, ClientInfoStatus],
      cause: Throwable
  ) = this(reason, sqlState, 0, failedProperties, cause)
  def this(
      reason: String,
      sqlState: String,
      vendorCode: Int,
      failedProperties: util.Map[String, ClientInfoStatus]
  ) = this(reason, sqlState, vendorCode, failedProperties, null)

  def getFailedProperties(): util.Map[String, ClientInfoStatus] =
    failedProperties
}
