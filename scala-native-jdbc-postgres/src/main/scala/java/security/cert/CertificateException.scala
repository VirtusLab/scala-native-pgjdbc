/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security.cert

/** JDK-shaped `java.security.cert.CertificateException` for Scala Native
  * (missing from javalib).
  *
  * Indicates one of a variety of certificate problems. Declared for the SSL
  * slice (channel binding, `TlsServerEndpoint`).
  */
class CertificateException(message: String, cause: Throwable)
    extends java.security.GeneralSecurityException(message, cause) {
  def this() = this(null, null)
  def this(message: String) = this(message, null)
  def this(cause: Throwable) =
    this(if (cause == null) null else cause.toString, cause)
}
