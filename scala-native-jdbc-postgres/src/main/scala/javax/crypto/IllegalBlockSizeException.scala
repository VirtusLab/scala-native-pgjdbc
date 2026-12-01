/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.crypto

/** JDK-shaped `javax.crypto.IllegalBlockSizeException` for Scala Native (missing from javalib): the
  * input length does not match the cipher's block size.
  */
class IllegalBlockSizeException(message: String) extends java.security.GeneralSecurityException(message, null) {
  def this() = this(null)
}
