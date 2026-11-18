package javax.crypto

/** JDK-shaped `javax.crypto.BadPaddingException` for Scala Native (missing from javalib).
  *
  * Data is not padded properly.
  */
class BadPaddingException(message: String) extends java.security.GeneralSecurityException(message, null) {
  def this() = this(null)
}
