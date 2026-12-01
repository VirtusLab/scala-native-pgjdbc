/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security

/** JDK-shaped `java.security.KeyManagementException` for Scala Native (missing from javalib).
  *
  * General key management exception (for example from `SSLContext.init`).
  */
class KeyManagementException(message: String, cause: Throwable) extends KeyException(message, cause) {
  def this() = this(null, null)
  def this(message: String) = this(message, null)
  def this(cause: Throwable) = this(if (cause == null) null else cause.toString, cause)
}
