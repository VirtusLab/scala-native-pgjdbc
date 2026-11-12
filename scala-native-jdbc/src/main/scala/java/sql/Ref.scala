package java.sql

trait Ref {
  def getBaseTypeName(): String
  def getObject(map: java.util.Map[String, Class[?]]): AnyRef
  def getObject(): AnyRef
  def setObject(value: AnyRef): Unit
}
