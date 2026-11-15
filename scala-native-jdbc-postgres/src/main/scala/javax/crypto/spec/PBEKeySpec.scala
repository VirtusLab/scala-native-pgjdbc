/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.crypto.spec

import java.security.spec.KeySpec
import java.util.Arrays

/** JDK-shaped `javax.crypto.spec.PBEKeySpec` for Scala Native (missing from
  * javalib). A user-chosen password for password-based encryption (PBE) or key
  * derivation (PBKDF2), with optional salt, iteration count and key length.
  *
  * The password is copied on construction and on `getPassword`; callers should
  * `clearPassword` when done.
  */
class PBEKeySpec(password: Array[Char]) extends KeySpec {

  private var passwordCopy: Array[Char] =
    if (password == null || password.length == 0) new Array[Char](0)
    else password.clone()
  private var salt: Array[Byte] = null
  private var iterationCount: Int = 0
  private var keyLength: Int = 0

  /** Constructor that takes a password, salt and iteration count for generating
    * a PBEKey of fixed-key-size PBE ciphers.
    *
    * @throws NullPointerException
    *   if `salt` is null
    * @throws IllegalArgumentException
    *   if `salt` is empty or `iterationCount` is not positive
    */
  def this(password: Array[Char], salt: Array[Byte], iterationCount: Int) = {
    this(password)
    if (salt == null) {
      throw new NullPointerException("the salt parameter must be non-null")
    } else if (salt.length == 0) {
      throw new IllegalArgumentException(
        "the salt parameter must be non-empty"
      )
    }
    this.salt = salt.clone()
    if (iterationCount <= 0) {
      throw new IllegalArgumentException("invalid iterationCount value")
    }
    this.iterationCount = iterationCount
  }

  /** Constructor that takes a password, salt, iteration count and to-be-derived
    * key length (in bits) for generating a PBEKey of variable-key-size PBE
    * ciphers.
    *
    * @throws NullPointerException
    *   if `salt` is null
    * @throws IllegalArgumentException
    *   if `salt` is empty, or `iterationCount` or `keyLength` is not positive
    */
  def this(
      password: Array[Char],
      salt: Array[Byte],
      iterationCount: Int,
      keyLength: Int
  ) = {
    this(password, salt, iterationCount)
    if (keyLength <= 0) {
      throw new IllegalArgumentException("invalid keyLength value")
    }
    this.keyLength = keyLength
  }

  /** Clears the internal copy of the password. */
  final def clearPassword(): Unit =
    if (passwordCopy != null) {
      Arrays.fill(passwordCopy, ' ')
      passwordCopy = null
    }

  /** Returns a copy of the password.
    *
    * @throws IllegalStateException
    *   if the password has been cleared
    */
  final def getPassword(): Array[Char] = {
    if (passwordCopy == null) {
      throw new IllegalStateException("password has been cleared")
    }
    passwordCopy.clone()
  }

  /** Returns a copy of the salt, or null if not specified. */
  final def getSalt(): Array[Byte] =
    if (salt != null) salt.clone() else null

  /** Returns the iteration count, or 0 if not specified. */
  final def getIterationCount(): Int = iterationCount

  /** Returns the to-be-derived key length in bits, or 0 if not specified. */
  final def getKeyLength(): Int = keyLength
}
