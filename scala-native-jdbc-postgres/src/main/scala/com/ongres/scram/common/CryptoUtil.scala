/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common

import java.security.InvalidKeyException
import java.security.SecureRandom
import java.security.spec.InvalidKeySpecException
import java.util.Locale

import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

import com.ongres.scram.common.exception.ScramRuntimeException
import com.ongres.scram.common.util.Preconditions.checkArgument
import com.ongres.scram.common.util.Preconditions.checkNotNull
import com.ongres.scram.common.util.Preconditions.gt0

/** Utility static methods for cryptography related tasks.
  */
private[common] object CryptoUtil {

  /** Compute the "Hi" function for SCRAM.
    *
    * {{{
    *      Hi(str, salt, i):
    *
    *      U1   := HMAC(str, salt + INT(1))
    *      U2   := HMAC(str, U1)
    *      ...
    *      Ui-1 := HMAC(str, Ui-2)
    *      Ui   := HMAC(str, Ui-1)
    *
    *      Hi := U1 XOR U2 XOR ... XOR Ui
    *
    *       where "i" is the iteration count, "+" is the string concatenation
    *       operator, and INT(g) is a 4-octet encoding of the integer g, most
    *       significant octet first.
    *
    *       Hi() is, essentially, PBKDF2 [RFC2898] with HMAC() as the
    *       pseudorandom function (PRF) and with dkLen == output length of
    *       HMAC() == output length of H().
    * }}}
    *
    * @param secretKeyFactory
    *   The SecretKeyFactory to generate the SecretKey
    * @param keyLength
    *   The length of the key (in bits)
    * @param password
    *   The char array to compute the Hi function
    * @param salt
    *   The salt
    * @param iterationCount
    *   The number of iterations
    * @return
    *   The bytes of the computed Hi value
    * @throws ScramRuntimeException
    *   if unsupported PBEKeySpec
    */
  def hi(
      secretKeyFactory: SecretKeyFactory,
      keyLength: Int,
      password: Array[Char],
      salt: Array[Byte],
      iterationCount: Int
  ): Array[Byte] = {
    try {
      val spec = new PBEKeySpec(password, salt, iterationCount, keyLength)
      val key: SecretKey = secretKeyFactory.generateSecret(spec)
      spec.clearPassword()
      key.getEncoded()
    } catch {
      case ex: InvalidKeySpecException =>
        throw new ScramRuntimeException(
          String.format(
            Locale.ROOT,
            "Platform error: unsupported PBEKeySpec for %s algorithm",
            secretKeyFactory.getAlgorithm()
          ),
          ex
        )
    }
  }

  /** Computes the HMAC of a given message.
    *
    * {{{
    * HMAC(key, str): Apply the HMAC keyed hash algorithm (defined in
    * [RFC2104]) using the octet string represented by "key" as the key
    * and the octet string "str" as the input string.  The size of the
    * result is the hash result size for the hash function in use.  For
    * example, it is 20 octets for SHA-1 (see [RFC3174]).
    * }}}
    *
    * @param secretKeySpec
    *   A key of the given algorithm
    * @param mac
    *   A MAC instance of the given algorithm
    * @param message
    *   The message to compute the HMAC
    * @return
    *   The bytes of the computed HMAC value
    * @throws ScramRuntimeException
    *   unsupported key for HMAC algorithm
    */
  def hmac(
      secretKeySpec: SecretKeySpec,
      mac: Mac,
      message: Array[Byte]
  ): Array[Byte] = {
    try {
      mac.init(secretKeySpec)
    } catch {
      case ex: InvalidKeyException =>
        throw new ScramRuntimeException(
          String.format(
            Locale.ROOT,
            "Platform error: unsupported key for %s algorithm",
            mac.getAlgorithm()
          ),
          ex
        )
    }
    mac.doFinal(message)
  }

  /** Computes a byte-by-byte xor operation.
    * {{{
    * XOR: Apply the exclusive-or operation to combine the octet string
    * on the left of this operator with the octet string on the right of
    * this operator.  The length of the output and each of the two
    * inputs will be the same for this use.
    * }}}
    *
    * @param value1
    *   first value to apply xor
    * @param value2
    *   second value to apply xor
    * @return
    *   xor operation
    */
  def xor(value1: Array[Byte], value2: Array[Byte]): Array[Byte] = {
    checkNotNull(value1, "value1")
    checkNotNull(value2, "value2")
    checkArgument(
      value1.length == value2.length,
      "Both values must have the same length"
    )

    val result = new Array[Byte](value1.length)
    var i = 0
    while (i < value1.length) {
      result(i) = (value1(i) ^ value2(i)).toByte
      i += 1
    }

    result
  }

  /** Generates a random salt. Normally the output is encoded to Base64.
    *
    * @param saltSize
    *   The length of the salt, in bytes
    * @param random
    *   The SecureRandom to use
    * @return
    *   The bye[] representing the salt
    * @throws IllegalArgumentException
    *   if the saltSize is not positive, or if random is null
    */
  def salt(saltSize: Int, random: SecureRandom): Array[Byte] = {
    gt0(saltSize, "saltSize")
    checkNotNull(random, "random")
    val randomSalt = new Array[Byte](saltSize)
    random.nextBytes(randomSalt)
    randomSalt
  }

}
