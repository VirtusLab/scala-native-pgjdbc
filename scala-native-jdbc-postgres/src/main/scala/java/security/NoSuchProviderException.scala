/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security

/** JDK-shaped `java.security.NoSuchProviderException` for Scala Native (missing
  * from javalib).
  *
  * Thrown when a requested security provider is not available.
  */
class NoSuchProviderException(message: String)
    extends GeneralSecurityException(message) {
  def this() = this(null)
}
