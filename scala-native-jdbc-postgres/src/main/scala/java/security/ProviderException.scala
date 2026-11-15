/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package java.security

/** JDK-shaped `java.security.ProviderException` for Scala Native (missing from
  * javalib).
  *
  * Runtime exception for provider errors; the OpenSSL-backed shims throw it
  * when a libcrypto call fails.
  */
class ProviderException(message: String, cause: Throwable)
    extends RuntimeException(message, cause) {
  def this() = this(null, null)
  def this(message: String) = this(message, null)
  def this(cause: Throwable) =
    this(if (cause == null) null else cause.toString, cause)
}
