/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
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
