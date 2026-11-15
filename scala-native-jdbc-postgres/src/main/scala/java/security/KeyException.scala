/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package java.security

/** JDK-shaped `java.security.KeyException` for Scala Native (missing from
  * javalib).
  *
  * Basic key exception.
  */
class KeyException(message: String, cause: Throwable)
    extends GeneralSecurityException(message, cause) {
  def this() = this(null, null)
  def this(message: String) = this(message, null)
  def this(cause: Throwable) =
    this(if (cause == null) null else cause.toString, cause)
}
