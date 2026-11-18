package java.security

/** JDK-shaped `java.security.UnrecoverableEntryException` for Scala Native (missing from javalib).
  *
  * An entry in the key store cannot be recovered.
  */
class UnrecoverableEntryException(message: String) extends GeneralSecurityException(message, null) {
  def this() = this(null)
}
