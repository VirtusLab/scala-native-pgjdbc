/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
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
