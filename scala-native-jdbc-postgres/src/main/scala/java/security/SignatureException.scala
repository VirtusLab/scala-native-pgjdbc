package java.security

/** JDK-shaped `java.security.SignatureException` for Scala Native (missing from javalib).
  *
  * Generic signature exception.
  */
class SignatureException(message: String, cause: Throwable) extends GeneralSecurityException(message, cause) {
  def this() = this(null, null)
  def this(message: String) = this(message, null)
  def this(cause: Throwable) = this(if (cause == null) null else cause.toString, cause)
}
