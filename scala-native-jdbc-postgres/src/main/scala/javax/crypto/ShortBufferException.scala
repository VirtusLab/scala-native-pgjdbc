/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.crypto

/** JDK-shaped `javax.crypto.ShortBufferException` for Scala Native (missing
  * from javalib).
  *
  * Thrown when an output buffer is too short to hold the result.
  */
class ShortBufferException(message: String)
    extends java.security.GeneralSecurityException(message) {
  def this() = this(null)
}
