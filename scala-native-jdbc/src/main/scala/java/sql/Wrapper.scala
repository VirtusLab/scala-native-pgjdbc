package java.sql

trait Wrapper {
  def unwrap[T](iface: Class[T]): T
  def isWrapperFor(iface: Class[?]): Boolean
}
