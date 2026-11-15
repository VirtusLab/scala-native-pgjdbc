/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package java.security.cert

/** JDK-shaped `java.security.cert.CertificateEncodingException` for Scala
  * Native (missing from javalib).
  *
  * Thrown when an error occurs while encoding a certificate. Declared for the
  * SSL slice (channel binding, `TlsServerEndpoint`).
  */
class CertificateEncodingException(message: String, cause: Throwable)
    extends CertificateException(message, cause) {
  def this() = this(null, null)
  def this(message: String) = this(message, null)
  def this(cause: Throwable) =
    this(if (cause == null) null else cause.toString, cause)
}
