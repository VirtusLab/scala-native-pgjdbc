/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security

/** JDK-shaped `java.security.InvalidParameterException` for Scala Native (missing from javalib): an
  * invalid parameter passed to a method.
  */
class InvalidParameterException(message: String, cause: Throwable)
    extends IllegalArgumentException(message, cause) {
  def this() = this(null, null)
  def this(message: String) = this(message, null)
}
