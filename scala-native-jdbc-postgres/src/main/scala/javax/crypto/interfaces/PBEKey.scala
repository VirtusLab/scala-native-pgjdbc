/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.crypto.interfaces

import javax.crypto.SecretKey

/** JDK-shaped `javax.crypto.interfaces.PBEKey` for Scala Native (missing from
  * javalib). The interface to a PBE key; implemented by the keys
  * `SecretKeyFactory` derives with PBKDF2.
  */
trait PBEKey extends SecretKey {

  /** A copy of the password. */
  def getPassword(): Array[Char]

  /** A copy of the salt, or null if not specified. */
  def getSalt(): Array[Byte]

  /** The iteration count, or 0 if not specified. */
  def getIterationCount(): Int
}
