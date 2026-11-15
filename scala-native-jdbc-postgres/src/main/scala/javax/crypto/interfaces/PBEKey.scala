/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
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
