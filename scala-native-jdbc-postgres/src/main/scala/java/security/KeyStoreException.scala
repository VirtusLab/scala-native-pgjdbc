package java.security

/** JDK-shaped `java.security.KeyStoreException` for Scala Native (missing from javalib).
  *
  * Generic key store exception.
  */
class KeyStoreException(message: String, cause: Throwable) extends GeneralSecurityException(message, cause) {
  def this() = this(null, null)
  def this(message: String) = this(message, null)
  def this(cause: Throwable) = this(if (cause == null) null else cause.toString, cause)
}
