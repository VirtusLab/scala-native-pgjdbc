/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common

import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest
import java.security.SecureRandom

import com.ongres.scram.common.util.Preconditions

/** Utility functions (mostly crypto) for SCRAM.
  */
object ScramFunctions {

  private val CLIENT_KEY_HMAC_MESSAGE: Array[Byte] =
    "Client Key".getBytes(UTF_8)
  private val SERVER_KEY_HMAC_MESSAGE: Array[Byte] =
    "Server Key".getBytes(UTF_8)

  /** Compute the salted password, based on the given SCRAM mechanism, the
    * String preparation algorithm, the provided salt and the number of
    * iterations.
    *
    * {{{
    *      SaltedPassword  := Hi(Normalize(password), salt, i)
    * }}}
    *
    * @param scramMechanism
    *   The SCRAM mechanism
    * @param stringPreparation
    *   The String preparation
    * @param password
    *   The non-salted password
    * @param salt
    *   The bytes representing the salt
    * @param iterationCount
    *   The number of iterations
    * @return
    *   The salted password
    */
  def saltedPassword(
      scramMechanism: ScramMechanism,
      stringPreparation: StringPreparation,
      password: Array[Char],
      salt: Array[Byte],
      iterationCount: Int
  ): Array[Byte] = {
    scramMechanism.saltedPassword(
      stringPreparation,
      password,
      salt,
      iterationCount
    )
  }

  /** Computes the HMAC of the message and key, using the given SCRAM mechanism.
    *
    * {{{
    *     HMAC(key, str)
    * }}}
    *
    * @param scramMechanism
    *   The SCRAM mechanism
    * @param message
    *   The message to compute the HMAC
    * @param key
    *   The key used to initialize the MAC
    * @return
    *   The computed HMAC
    */
  def hmac(
      scramMechanism: ScramMechanism,
      key: Array[Byte],
      message: Array[Byte]
  ): Array[Byte] = {
    scramMechanism.hmac(key, message)
  }

  /** Generates a client key, from the salted password.
    *
    * {{{
    *      ClientKey := HMAC(SaltedPassword, "Client Key")
    * }}}
    *
    * @param scramMechanism
    *   The SCRAM mechanism
    * @param saltedPassword
    *   The salted password
    * @return
    *   The client key
    */
  def clientKey(
      scramMechanism: ScramMechanism,
      saltedPassword: Array[Byte]
  ): Array[Byte] = {
    hmac(scramMechanism, saltedPassword, CLIENT_KEY_HMAC_MESSAGE)
  }

  /** Generates a server key, from the salted password.
    *
    * {{{
    *      ServerKey := HMAC(SaltedPassword, "Server Key")
    * }}}
    *
    * @param scramMechanism
    *   The SCRAM mechanism
    * @param saltedPassword
    *   The salted password
    * @return
    *   The server key
    */
  def serverKey(
      scramMechanism: ScramMechanism,
      saltedPassword: Array[Byte]
  ): Array[Byte] = {
    hmac(scramMechanism, saltedPassword, SERVER_KEY_HMAC_MESSAGE)
  }

  /** Computes the hash function of a given value, based on the SCRAM mechanism
    * hash function.
    *
    * {{{
    *     H(str)
    * }}}
    *
    * @param scramMechanism
    *   The SCRAM mechanism
    * @param message
    *   The message to hash
    * @return
    *   The hashed value
    */
  def hash(
      scramMechanism: ScramMechanism,
      message: Array[Byte]
  ): Array[Byte] = {
    scramMechanism.digest(message)
  }

  /** Generates a stored key, from the salted password.
    *
    * {{{
    *      StoredKey := H(ClientKey)
    * }}}
    *
    * @param scramMechanism
    *   The SCRAM mechanism
    * @param clientKey
    *   The client key
    * @return
    *   The stored key
    */
  def storedKey(
      scramMechanism: ScramMechanism,
      clientKey: Array[Byte]
  ): Array[Byte] = {
    hash(scramMechanism, clientKey)
  }

  /** Computes the SCRAM client signature.
    *
    * {{{
    *      ClientSignature := HMAC(StoredKey, AuthMessage)
    * }}}
    *
    * @param scramMechanism
    *   The SCRAM mechanism
    * @param storedKey
    *   The stored key
    * @param authMessage
    *   The auth message
    * @return
    *   The client signature
    */
  def clientSignature(
      scramMechanism: ScramMechanism,
      storedKey: Array[Byte],
      authMessage: String
  ): Array[Byte] = {
    hmac(scramMechanism, storedKey, authMessage.getBytes(UTF_8))
  }

  /** Computes the SCRAM client proof to be sent to the server on the
    * client-final-message.
    *
    * {{{
    *      ClientProof := ClientKey XOR ClientSignature
    * }}}
    *
    * @param clientKey
    *   The client key
    * @param clientSignature
    *   The client signature
    * @return
    *   The client proof
    */
  def clientProof(
      clientKey: Array[Byte],
      clientSignature: Array[Byte]
  ): Array[Byte] = {
    CryptoUtil.xor(clientKey, clientSignature)
  }

  /** Compute the SCRAM server signature.
    *
    * {{{
    *      ServerSignature := HMAC(ServerKey, AuthMessage)
    * }}}
    *
    * @param scramMechanism
    *   The SCRAM mechanism
    * @param serverKey
    *   The server key
    * @param authMessage
    *   The auth message
    * @return
    *   The server signature
    */
  def serverSignature(
      scramMechanism: ScramMechanism,
      serverKey: Array[Byte],
      authMessage: String
  ): Array[Byte] = {
    hmac(scramMechanism, serverKey, authMessage.getBytes(UTF_8))
  }

  /** Verifies that a provided client proof is correct.
    *
    * @param scramMechanism
    *   The SCRAM mechanism
    * @param clientProof
    *   The provided client proof
    * @param storedKey
    *   The stored key
    * @param authMessage
    *   The auth message
    * @return
    *   True if the client proof is correct
    */
  def verifyClientProof(
      scramMechanism: ScramMechanism,
      clientProof: Array[Byte],
      storedKey: Array[Byte],
      authMessage: String
  ): Boolean = {
    val clientSignature =
      ScramFunctions.clientSignature(scramMechanism, storedKey, authMessage)
    val clientKey = CryptoUtil.xor(clientSignature, clientProof)
    val computedStoredKey = hash(scramMechanism, clientKey)
    MessageDigest.isEqual(storedKey, computedStoredKey)
  }

  /** Verifies that a provided server proof is correct.
    *
    * @param scramMechanism
    *   The SCRAM mechanism
    * @param serverKey
    *   The server key
    * @param authMessage
    *   The auth message
    * @param serverSignature
    *   The provided server signature
    * @return
    *   True if the server signature is correct
    */
  def verifyServerSignature(
      scramMechanism: ScramMechanism,
      serverKey: Array[Byte],
      authMessage: String,
      serverSignature: Array[Byte]
  ): Boolean = {
    val computedServerSignature =
      ScramFunctions.serverSignature(scramMechanism, serverKey, authMessage)
    MessageDigest.isEqual(serverSignature, computedServerSignature)
  }

  /** Generates a random string (called a 'nonce'), composed of ASCII printable
    * characters, except comma (',').
    *
    * @param nonceSize
    *   The length of the nonce, in characters/bytes
    * @param random
    *   The SecureRandom to use
    * @return
    *   The String representing the nonce
    * @throws IllegalArgumentException
    *   if the nonceSize is not positive, or if random is null
    */
  def nonce(nonceSize: Int, random: SecureRandom): String = {
    Preconditions.gt0(nonceSize, "nonceSize")
    Preconditions.checkNotNull(random, "random")
    val nonceBuilder = new java.lang.StringBuilder(nonceSize)
    while (nonceBuilder.length() < nonceSize) {
      val codePoint = random.nextInt(0x7e - 0x21 + 1) + 0x21
      if (codePoint != ',') {
        nonceBuilder.append(codePoint.toChar)
      }
    }
    nonceBuilder.toString()
  }

  /** Generates a random salt that can be used to generate a salted password.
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
    CryptoUtil.salt(saltSize, random)
  }

  /** The AuthMessage is computed by concatenating messages from the
    * authentication exchange.
    *
    * {{{
    *      AuthMessage := client-first-message-bare + "," +
    *                                    server-first-message + "," +
    *                                    client-final-message-without-proof
    * }}}
    *
    * @param clientFirstMessage
    *   the {@link ClientFirstMessage ClientFirstMessage}
    * @param serverFirstMessage
    *   the {@link ServerFirstMessage ServerFirstMessage}
    * @param cbindData
    *   the channel binding data, or null
    * @return
    *   the AuthMessage
    */
  def authMessage(
      clientFirstMessage: ClientFirstMessage,
      serverFirstMessage: ServerFirstMessage,
      cbindData: Array[Byte]
  ): String = {
    val sb = clientFirstMessage
      .clientFirstMessageBare(new java.lang.StringBuilder(96))
      .append(',')
      .append(serverFirstMessage)
      .append(',')
    ClientFinalMessage.withoutProof(
      sb,
      clientFirstMessage.getGs2Header(),
      cbindData,
      serverFirstMessage.getNonce()
    )
    sb.toString()
  }

}
