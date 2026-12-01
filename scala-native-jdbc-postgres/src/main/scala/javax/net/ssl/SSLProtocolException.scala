/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.net.ssl

/** JDK-shaped `javax.net.ssl.SSLProtocolException` for Scala Native (missing from javalib).
  *
  * An error in the operation of the SSL protocol.
  */
class SSLProtocolException(reason: String, cause: Throwable) extends SSLException(reason, cause) {
  def this(reason: String) = this(reason, null)
}
