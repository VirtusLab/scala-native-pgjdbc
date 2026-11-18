package java.security

/** JDK-shaped `java.security.UnrecoverableKeyException` for Scala Native (missing from javalib).
  *
  * A key in the key store cannot be recovered (for example a wrong password).
  */
class UnrecoverableKeyException(message: String) extends UnrecoverableEntryException(message) {
  def this() = this(null)
}
