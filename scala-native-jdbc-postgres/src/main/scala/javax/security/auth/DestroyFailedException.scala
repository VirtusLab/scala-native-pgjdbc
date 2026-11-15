/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.security.auth

/** JDK-shaped `javax.security.auth.DestroyFailedException` for Scala Native
  * (missing from javalib).
  *
  * Signals that a `destroy` operation failed.
  */
class DestroyFailedException(message: String) extends Exception(message) {
  def this() = this(null)
}
