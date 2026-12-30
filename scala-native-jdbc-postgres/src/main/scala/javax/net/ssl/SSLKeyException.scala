/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.net.ssl

/** JDK-shaped `javax.net.ssl.SSLKeyException` for Scala Native (missing from javalib).
  *
  * A bad SSL key.
  */
class SSLKeyException(reason: String, cause: Throwable) extends SSLException(reason, cause) {
  def this(reason: String) = this(reason, null)
}
