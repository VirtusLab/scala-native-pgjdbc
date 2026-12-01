/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.net.ssl

/** JDK-shaped `javax.net.ssl.SSLHandshakeException` for Scala Native (missing from javalib).
  *
  * The client and server could not negotiate the desired level of security.
  */
class SSLHandshakeException(reason: String, cause: Throwable) extends SSLException(reason, cause) {
  def this(reason: String) = this(reason, null)
}
