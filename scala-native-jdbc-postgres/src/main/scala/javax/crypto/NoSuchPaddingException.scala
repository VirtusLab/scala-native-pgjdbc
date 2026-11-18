package javax.crypto

/** JDK-shaped `javax.crypto.NoSuchPaddingException` for Scala Native (missing from javalib).
  *
  * A padding mechanism is requested but not available.
  */
class NoSuchPaddingException(message: String) extends java.security.GeneralSecurityException(message, null) {
  def this() = this(null)
}
