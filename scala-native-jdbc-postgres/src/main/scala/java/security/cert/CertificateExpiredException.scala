package java.security.cert

/** JDK-shaped `java.security.cert.CertificateExpiredException` for Scala Native (missing from javalib).
  *
  * The current date or the given date is after the certificate's validity period.
  */
class CertificateExpiredException(message: String) extends CertificateException(message, null) {
  def this() = this(null)
}
