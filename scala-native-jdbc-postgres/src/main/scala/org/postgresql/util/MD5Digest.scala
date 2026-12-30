/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.security.{MessageDigest, NoSuchAlgorithmException}

/** MD5-based utility function to obfuscate passwords before network
  * transmission.
  *
  * @author
  *   Jeremy Wohl
  */
object MD5Digest {

  private val HEX_BYTES: Array[Byte] = Array(
    '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e',
    'f'
  )

  /** Encodes user/password/salt information in the following way:
    * MD5(MD5(password + user) + salt).
    *
    * @param user
    *   The connecting user.
    * @param password
    *   The connecting user's password.
    * @param salt
    *   A four-salt sent by the server.
    * @return
    *   A 35-byte array, comprising the string "md5" and an MD5 digest.
    */
  def encode(
      user: Array[Byte],
      password: Array[Byte],
      salt: Array[Byte]
  ): Array[Byte] = {
    try {
      val md = MessageDigest.getInstance("MD5")

      md.update(password)
      md.update(user)
      var digest = md.digest()

      val hexDigest = new Array[Byte](35)

      bytesToHex(digest, hexDigest, 0)
      md.update(hexDigest, 0, 32)
      md.update(salt)
      digest = md.digest()

      bytesToHex(digest, hexDigest, 3)
      hexDigest(0) = 'm'.toByte
      hexDigest(1) = 'd'.toByte
      hexDigest(2) = '5'.toByte

      hexDigest
    } catch {
      case e: NoSuchAlgorithmException =>
        throw new IllegalStateException("Unable to encode password with MD5", e)
    }
  }

  /*
   * Turn 16-byte stream into a human-readable 32-byte hex string
   */
  def bytesToHex(bytes: Array[Byte], hex: Array[Byte], offset: Int): Unit = {
    var pos = offset
    var i = 0
    while (i < 16) {
      // bit twiddling converts to int, so just do it once here for both operations
      val c = bytes(i) & 0xff
      hex(pos) = HEX_BYTES(c >> 4)
      pos += 1
      hex(pos) = HEX_BYTES(c & 0xf)
      pos += 1
      i += 1
    }
  }
}
