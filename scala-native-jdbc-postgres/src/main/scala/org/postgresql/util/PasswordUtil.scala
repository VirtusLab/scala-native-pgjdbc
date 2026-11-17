/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import org.postgresql.core.Utils

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.{MessageDigest, NoSuchAlgorithmException, SecureRandom}
import java.sql.SQLException
import java.util.{Arrays, Objects}

object PasswordUtil {
  private val DEFAULT_ITERATIONS: Int = 4096
  private val DEFAULT_SALT_LENGTH: Int = 16

  private object SecureRandomHolder {
    val INSTANCE: SecureRandom = new SecureRandom()
  }

  private def getSecureRandom(): SecureRandom = SecureRandomHolder.INSTANCE

  /** Generate the encoded text representation of the given password for
    * SCRAM-SHA-256 authentication.
    *
    * TODO: The scala-native-jdbc driver delegates SCRAM authentication to
    * libpq. The upstream Java implementation depends on the `com.ongres.scram`
    * library, which is not available in the Native build. This method throws
    * [[UnsupportedOperationException]] until an equivalent implementation is
    * provided.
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
    try
      throw new UnsupportedOperationException(
        "SCRAM-SHA-256 encoding is not yet implemented in scala-native-jdbc; " +
          "authentication is delegated to libpq at connection time."
      )
    finally
      Arrays.fill(password, 0.toChar)
  }

  /** Encode the given password for SCRAM-SHA-256 authentication using the
    * default iteration count and a random salt.
    */
  def encodeScramSha256(password: Array[Char]): String = {
    Objects.requireNonNull(password, "password")
    try {
      val salt = new Array[Byte](DEFAULT_SALT_LENGTH)
      getSecureRandom().nextBytes(salt)
      encodeScramSha256(password, DEFAULT_ITERATIONS, salt)
    } finally {
      Arrays.fill(password, 0.toChar)
    }
  }

  /** Encode the given password for use with md5 authentication.
    */
  @deprecated("prefer encodeScramSha256(char[]) for better security.")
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
