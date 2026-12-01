/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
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
