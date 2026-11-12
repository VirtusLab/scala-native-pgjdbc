package javax.naming

class NamingException(message: String | Null) extends Exception(message) {
  def this() = this(null)
}
