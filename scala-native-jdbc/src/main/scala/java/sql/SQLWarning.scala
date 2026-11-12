package java.sql

class SQLWarning(
    reason: String = null,
    sqlState: String = null,
    vendorCode: Int = 0
) extends SQLException(reason, sqlState, vendorCode) {

  def this(reason: String) = this(reason, null, 0)
  def this(reason: String, sqlState: String) = this(reason, sqlState, 0)

  private var _nextWarning: SQLWarning = null

  def getNextWarning(): SQLWarning = _nextWarning

  def setNextWarning(w: SQLWarning): Unit = {
    var last = this
    while (last.getNextWarning() != null) {
      last = last.getNextWarning()
    }
    last._nextWarning = w
  }
}
