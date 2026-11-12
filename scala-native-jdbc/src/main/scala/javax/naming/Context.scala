package javax.naming

trait Context {
  def lookup(name: Name): AnyRef | Null
  def lookup(name: String): AnyRef | Null
}
