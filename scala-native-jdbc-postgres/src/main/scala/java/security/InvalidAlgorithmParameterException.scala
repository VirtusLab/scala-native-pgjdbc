package java.security

/** JDK-shaped `java.security.InvalidAlgorithmParameterException` for Scala Native (missing from javalib).
  *
  * Invalid or inappropriate algorithm parameters.
  */
class InvalidAlgorithmParameterException(message: String, cause: Throwable) extends GeneralSecurityException(message, cause) {
  def this() = this(null, null)
  def this(message: String) = this(message, null)
  def this(cause: Throwable) = this(if (cause == null) null else cause.toString, cause)
}
