/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package java.security.spec

/** JDK-shaped `java.security.spec.InvalidKeySpecException` for Scala Native
  * (missing from javalib).
  *
  * Thrown for invalid key specifications.
  */
class InvalidKeySpecException(message: String, cause: Throwable)
    extends java.security.GeneralSecurityException(message, cause) {
  def this() = this(null, null)
  def this(message: String) = this(message, null)
  def this(cause: Throwable) =
    this(if (cause == null) null else cause.toString, cause)
}
