package java.sql

trait Array {
  def getBaseTypeName(): String
  def getBaseType(): Int
  def getArray(): AnyRef
  def getArray(map: java.util.Map[String, Class[?]]): AnyRef
  def getArray(index: Long, count: Int): AnyRef
  def getResultSet(): ResultSet
  def getResultSet(map: java.util.Map[String, Class[?]]): ResultSet
  def getResultSet(index: Long, count: Int): ResultSet
  def free(): Unit
}
