/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security.cert

/** JDK-shaped `java.security.cert.CertificateParsingException` for Scala Native (missing from javalib).
  *
  * A certificate could not be parsed.
  */
class CertificateParsingException(message: String, cause: Throwable) extends CertificateException(message, cause) {
  def this() = this(null, null)
  def this(message: String) = this(message, null)
  def this(cause: Throwable) = this(if (cause == null) null else cause.toString, cause)
}
