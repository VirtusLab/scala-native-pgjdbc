package java.sql

import java.util

class SQLClientInfoException(
    reason: String,
    sqlState: String,
    vendorCode: Int,
    failedProperties: util.Map[String, ClientInfoStatus]
) extends SQLException(reason, sqlState, vendorCode) {

  def this() = this(null, null, 0, null)
  def this(failedProperties: util.Map[String, ClientInfoStatus]) =
    this(null, null, 0, failedProperties)
  def this(
      reason: String,
      failedProperties: util.Map[String, ClientInfoStatus]
  ) =
    this(reason, null, 0, failedProperties)

  def getFailedProperties(): util.Map[String, ClientInfoStatus] =
    failedProperties
}
