package java.sql

class SQLFeatureNotSupportedException(
    reason: String,
    sqlState: String,
    vendorCode: Int
) extends SQLException(reason, sqlState, vendorCode) {

  def this() = this(null, null, 0)
  def this(reason: String) = this(reason, null, 0)
  def this(reason: String, sqlState: String) = this(reason, sqlState, 0)
}
