/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import org.postgresql.core.Utils

import com.ongres.scram.common.ScramFunctions
import com.ongres.scram.common.ScramMechanism
import com.ongres.scram.common.StringPreparation

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.{MessageDigest, NoSuchAlgorithmException, SecureRandom}
import java.sql.SQLException
import java.util.{Arrays, Base64, Objects}

object PasswordUtil {
  private val DEFAULT_ITERATIONS: Int = 4096
  private val DEFAULT_SALT_LENGTH: Int = 16

  private object SecureRandomHolder {
    val INSTANCE: SecureRandom = new SecureRandom()
  }

  private def getSecureRandom(): SecureRandom = SecureRandomHolder.INSTANCE

  /** Generate the encoded text representation of the given password for
    * SCRAM-SHA-256 authentication. The return value of this method is the literal
    * text that may be used when creating or modifying a user with the given
    * password without the surrounding single quotes.
    *
    * @param password   The plain text of the user's password. The implementation will zero out
    *                   the array after use
    * @param iterations The number of iterations of the hashing algorithm to
    *                   perform
    * @param salt       The random salt value
    * @return The text representation of the password encrypted for SCRAM-SHA-256
    *         authentication
    */
  def encodeScramSha256(
      password: Array[Char],
      iterations: Int,
      salt: Array[Byte]
  ): String = {
    Objects.requireNonNull(password, "password")
    Objects.requireNonNull(salt, "salt")
    if (iterations <= 0) {
      throw new IllegalArgumentException("iterations must be greater than zero")
    }
    if (salt.length == 0) {
      throw new IllegalArgumentException(
        "salt length must be greater than zero"
      )
    }
    try {
      val scramSha256 = ScramMechanism.SCRAM_SHA_256
      val saltedPassword = ScramFunctions.saltedPassword(scramSha256,
        StringPreparation.POSTGRESQL_PREPARATION, password, salt, iterations)
      val clientKey = ScramFunctions.clientKey(scramSha256, saltedPassword)
      val storedKey = ScramFunctions.storedKey(scramSha256, clientKey)
      val serverKey = ScramFunctions.serverKey(scramSha256, saltedPassword)

      scramSha256.getName() +
        "$" + iterations +
        ":" + Base64.getEncoder().encodeToString(salt) +
        "$" + Base64.getEncoder().encodeToString(storedKey) +
        ":" + Base64.getEncoder().encodeToString(serverKey)
    } finally {
      Arrays.fill(password, 0.toChar)
    }
  }

  /** Encode the given password for SCRAM-SHA-256 authentication using the default
    * iteration count and a random salt.
    *
    * @param password The plain text of the user's password. The implementation will zero out the
    *                 array after use
    * @return The text representation of the password encrypted for SCRAM-SHA-256
    *         authentication
    */
  def encodeScramSha256(password: Array[Char]): String = {
    Objects.requireNonNull(password, "password")
    try {
      val salt = ScramFunctions.salt(DEFAULT_SALT_LENGTH, getSecureRandom())
      encodeScramSha256(password, DEFAULT_ITERATIONS, salt)
    } finally {
      Arrays.fill(password, 0.toChar)
    }
  }

  /** Encode the given password for use with md5 authentication. The PostgreSQL
    * server uses the username as the per-user salt so that must also be provided.
    * The return value of this method is the literal text that may be used when
    * creating or modifying a user with the given password without the surrounding
    * single quotes.
    *
    * @param user     The username of the database user
    * @param password The plain text of the user's password. The implementation will zero out the
    *                 array after use
    * @return The text representation of the password encrypted for md5
    *         authentication.
    * @deprecated prefer `org.postgresql.PGConnection#alterUserPassword(String, char[], String)`
    *             or `encodeScramSha256(char[])` for better security.
    */
  @deprecated("prefer PGConnection.alterUserPassword(String, char[], String) or encodeScramSha256(char[]) for better security.")
  def encodeMd5(user: String, password: Array[Char]): String = {
    Objects.requireNonNull(user, "user")
    Objects.requireNonNull(password, "password")
    var passwordBytes: ByteBuffer | Null = null
    try {
      passwordBytes = StandardCharsets.UTF_8.encode(CharBuffer.wrap(password))
      val userBytes = user.getBytes(StandardCharsets.UTF_8)
      val md = MessageDigest.getInstance("MD5")

      md.update(passwordBytes)
      md.update(userBytes)
      val digest = md.digest() // 16-byte MD5

      val encodedPassword = new Array[Byte](35) // 3 + 2 x 16
      encodedPassword(0) = 'm'.toByte
      encodedPassword(1) = 'd'.toByte
      encodedPassword(2) = '5'.toByte
      MD5Digest.bytesToHex(digest, encodedPassword, 3)

      new String(encodedPassword, StandardCharsets.UTF_8)
    } catch {
      case e: NoSuchAlgorithmException =>
        throw new IllegalStateException("Unable to encode password with MD5", e)
    } finally {
      Arrays.fill(password, 0.toChar)
      if (passwordBytes != null) {
        if (passwordBytes.hasArray()) {
          val array = passwordBytes.array()
          Arrays.fill(array, 0.toByte)
        } else {
          val limit = passwordBytes.limit()
          var i = 0
          while (i < limit) {
            passwordBytes.put(i, 0.toByte)
            i += 1
          }
        }
      }
    }
  }

  /** Encode the given password for the specified encryption type.
    * The word "encryption" is used here to match the verbiage in the PostgreSQL
    * server, i.e. the "password_encryption" setting. In reality, a cryptographic
    * digest / HMAC operation is being performed.
    * The database user is only required for the md5 encryption type.
    *
    * @param user           The username of the database user
    * @param password       The plain text of the user's password. The implementation will zero
    *                       out the array after use
    * @param encryptionType The encryption type for which to encode the user's
    *                       password. This should match the database's supported
    *                       methods and value of the password_encryption setting.
    * @return The encoded password
    * @throws SQLException If an error occurs encoding the password
    */
  @throws[SQLException]
  def encodePassword(
      user: String,
      password: Array[Char],
      encryptionType: String
  ): String = {
    Objects.requireNonNull(password, "password")
    Objects.requireNonNull(encryptionType, "encryptionType")
    encryptionType match {
      case "md5" =>
        return encodeMd5(user, password): @annotation.nowarn("cat=deprecation")
      case "on" | "off" | "scram-sha-256" =>
        return encodeScramSha256(password)
      case _ =>
    }
    // If we get here then it's an unhandled encryption type so we must wipe the array ourselves
    Arrays.fill(password, 0.toChar)
    throw new PSQLException(
      "Unable to determine encryption type: " + encryptionType,
      PSQLState.SYSTEM_ERROR
    )
  }

  /** Generate the SQL statement to alter a user's password using the given
    * encryption.
    * All other encryption settings for the password will use the driver's
    * defaults.
    *
    * @param user           The username of the database user
    * @param password       The plain text of the user's password. The implementation will zero
    *                       out the array after use
    * @param encryptionType The encryption type of the password
    * @return An SQL statement that may be executed to change the user's password
    * @throws SQLException If an error occurs encoding the password
    */
  @throws[SQLException]
  def genAlterUserPasswordSQL(
      user: String,
      password: Array[Char],
      encryptionType: String
  ): String = {
    try {
      val encodedPassword = encodePassword(user, password, encryptionType)
      val sb = new java.lang.StringBuilder()
      sb.append("ALTER USER ")
      Utils.escapeIdentifier(sb, user)
      sb.append(" PASSWORD '")
      // The choice of true / false for standard conforming strings does not matter
      // here as the value being escaped is generated by us and known to be hex
      // characters for all of the implemented password encryption methods.
      Utils.escapeLiteral(sb, encodedPassword, true)
      sb.append("'")
      sb.toString()
    } finally {
      Arrays.fill(password, 0.toChar)
    }
  }
}
