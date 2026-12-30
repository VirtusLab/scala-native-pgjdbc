/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security.cert

/** JDK-shaped `java.security.cert.CertificateNotYetValidException` for Scala Native (missing from javalib).
  *
  * The current date or the given date is before the certificate's validity period.
  */
class CertificateNotYetValidException(message: String) extends CertificateException(message, null) {
  def this() = this(null)
}
