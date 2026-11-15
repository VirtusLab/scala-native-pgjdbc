/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.internal.openssl

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.ProviderException
import java.util.Locale

import scala.scalanative.unsafe._
import scala.scalanative.unsigned._

/** Safe helpers over [[LibCrypto]] shared by the `java.security` and
  * `javax.crypto` shims: JDK algorithm name tables, error reporting, random
  * bytes and PBKDF2.
  *
  * Algorithm names are matched case-insensitively, like the JDK's provider
  * lookup, and include the JDK's standard aliases (`SHA`, `SHA1`, `SHA256`,
  * ...).
  */
object OpenSsl {

  /** Name of the (only) provider the shims pretend to be, for the APIs that
    * take a provider name. On the JDK every algorithm here is in `SUN` or
    * `SunJCE`.
    */
  val SunProviders: Set[String] = Set("SUN", "SunJCE")

  /** JDK MessageDigest name (upper case) -> OpenSSL digest name. */
  private val digestNames: Map[String, CString] = Map(
    "MD5" -> c"MD5",
    "SHA-1" -> c"SHA1",
    "SHA" -> c"SHA1",
    "SHA1" -> c"SHA1",
    "SHA-224" -> c"SHA224",
    "SHA224" -> c"SHA224",
    "SHA-256" -> c"SHA256",
    "SHA256" -> c"SHA256",
    "SHA-384" -> c"SHA384",
    "SHA384" -> c"SHA384",
    "SHA-512" -> c"SHA512",
    "SHA512" -> c"SHA512",
    "SHA-512/224" -> c"SHA512-224",
    "SHA512/224" -> c"SHA512-224",
    "SHA-512/256" -> c"SHA512-256",
    "SHA512/256" -> c"SHA512-256",
    "SHA3-224" -> c"SHA3-224",
    "SHA3-256" -> c"SHA3-256",
    "SHA3-384" -> c"SHA3-384",
    "SHA3-512" -> c"SHA3-512"
  )

  /** JDK Mac name (upper case) -> OpenSSL digest name used by HMAC. */
  private val hmacDigestNames: Map[String, CString] = Map(
    "HMACMD5" -> c"MD5",
    "HMACSHA1" -> c"SHA1",
    "HMACSHA224" -> c"SHA224",
    "HMACSHA256" -> c"SHA256",
    "HMACSHA384" -> c"SHA384",
    "HMACSHA512" -> c"SHA512",
    "HMACSHA512/224" -> c"SHA512-224",
    "HMACSHA512/256" -> c"SHA512-256",
    "HMACSHA3-224" -> c"SHA3-224",
    "HMACSHA3-256" -> c"SHA3-256",
    "HMACSHA3-384" -> c"SHA3-384",
    "HMACSHA3-512" -> c"SHA3-512"
  )

  /** JDK SecretKeyFactory name (upper case) -> (JDK PRF Mac name, OpenSSL
    * digest name).
    */
  private val pbkdf2Names: Map[String, (String, CString)] = Map(
    "PBKDF2WITHHMACSHA1" -> ("HmacSHA1", c"SHA1"),
    "PBKDF2WITHHMACSHA224" -> ("HmacSHA224", c"SHA224"),
    "PBKDF2WITHHMACSHA256" -> ("HmacSHA256", c"SHA256"),
    "PBKDF2WITHHMACSHA384" -> ("HmacSHA384", c"SHA384"),
    "PBKDF2WITHHMACSHA512" -> ("HmacSHA512", c"SHA512")
  )

  /** JDK SecureRandom algorithms (upper case) -> canonical name. All are backed
    * by `RAND_bytes`.
    */
  private val secureRandomNames: Map[String, String] = Map(
    "NATIVEPRNG" -> "NativePRNG",
    "NATIVEPRNGBLOCKING" -> "NativePRNGBlocking",
    "NATIVEPRNGNONBLOCKING" -> "NativePRNGNonBlocking",
    "SHA1PRNG" -> "SHA1PRNG",
    "DRBG" -> "DRBG"
  )

  private def key(name: String): String = name.toUpperCase(Locale.ENGLISH)

  /** The `EVP_MD*` for a JDK digest name, or null when unknown/unavailable. */
  def digest(jdkName: String): Ptr[Byte] =
    digestNames.get(key(jdkName)) match {
      case Some(n) => LibCrypto.EVP_get_digestbyname(n)
      case None    => null
    }

  /** The OpenSSL digest name and size for a JDK HMAC name, or None. */
  def hmacDigest(jdkName: String): Option[(CString, Int)] =
    hmacDigestNames.get(key(jdkName)).flatMap { n =>
      val md = LibCrypto.EVP_get_digestbyname(n)
      if (md == null || hmac == null) None
      else Some((n, LibCrypto.EVP_MD_get_size(md)))
    }

  /** The JDK PRF name and `EVP_MD*` for a JDK PBKDF2 name, or None. */
  def pbkdf2Prf(jdkName: String): Option[(String, Ptr[Byte])] =
    pbkdf2Names.get(key(jdkName)).flatMap { case (prf, n) =>
      val md = LibCrypto.EVP_get_digestbyname(n)
      if (md == null) None else Some((prf, md))
    }

  /** Canonical SecureRandom algorithm name, or None if not supported. */
  def secureRandomAlgorithm(jdkName: String): Option[String] =
    secureRandomNames.get(key(jdkName))

  /** The `EVP_MAC*` for HMAC, fetched once and kept for the process. */
  lazy val hmac: Ptr[Byte] =
    LibCrypto.EVP_MAC_fetch(null, c"HMAC", null)

  /** Pointer to `a(off)`, or a null pointer for an empty range. */
  def at(a: Array[Byte], off: Int, len: Int): Ptr[Byte] =
    if (len == 0) null else a.at(off)

  /** Text of the oldest queued OpenSSL error (and clears the queue). */
  def errorString(): String = {
    val first = LibCrypto.ERR_get_error()
    if (first == 0.toULong) "unknown OpenSSL error"
    else {
      // drain the rest of the queue so it does not leak into later calls
      while (LibCrypto.ERR_get_error() != 0.toULong) {}
      val buf = stackalloc[Byte](256)
      LibCrypto.ERR_error_string_n(first, buf, 256.toCSize)
      fromCString(buf)
    }
  }

  /** Throws a [[ProviderException]] describing a failed OpenSSL call. */
  def fail(operation: String): Nothing =
    throw new ProviderException(operation + " failed: " + errorString())

  def randomBytes(bytes: Array[Byte]): Unit =
    if (bytes.length > 0) {
      if (LibCrypto.RAND_bytes(bytes.at(0), bytes.length) != 1) {
        fail("RAND_bytes")
      }
    }

  def seed(bytes: Array[Byte]): Unit =
    if (bytes.length > 0) {
      LibCrypto.RAND_seed(bytes.at(0), bytes.length)
    }

  /** PBKDF2 with the given HMAC digest; `password` is already encoded. */
  def pbkdf2(
      md: Ptr[Byte],
      password: Array[Byte],
      salt: Array[Byte],
      iterationCount: Int,
      keyLengthBytes: Int
  ): Array[Byte] = {
    val out = new Array[Byte](keyLengthBytes)
    if (keyLengthBytes > 0) {
      // OpenSSL treats a null password as "", but a non-null pointer is
      // required for an empty salt
      val one = stackalloc[Byte](1)
      val passPtr = if (password.length == 0) one else password.at(0)
      val saltPtr = if (salt.length == 0) one else salt.at(0)
      val rc = LibCrypto.PKCS5_PBKDF2_HMAC(
        passPtr,
        password.length,
        saltPtr,
        salt.length,
        iterationCount,
        md,
        keyLengthBytes,
        out.at(0)
      )
      if (rc != 1) fail("PKCS5_PBKDF2_HMAC")
    }
    out
  }

  /** Password chars to bytes the way the JDK's PBKDF2 does it (UTF-8). */
  def passwordBytes(password: Array[Char]): Array[Byte] =
    new String(password).getBytes(StandardCharsets.UTF_8)

  /** Feeds a ByteBuffer to `update` like the JDK's
    * `*Spi.engineUpdate(ByteBuffer)`: directly from the backing array when
    * there is one, else in chunks.
    */
  def feed(input: ByteBuffer, update: (Array[Byte], Int, Int) => Unit): Unit = {
    if (input.hasRemaining()) {
      if (input.hasArray()) {
        val b = input.array()
        val ofs = input.arrayOffset()
        val pos = input.position()
        val lim = input.limit()
        update(b, ofs + pos, lim - pos)
        input.position(lim)
      } else {
        var len = input.remaining()
        val n = Math.min(4096, len)
        val tempArray = new Array[Byte](n)
        while (len > 0) {
          val chunk = Math.min(len, tempArray.length)
          input.get(tempArray, 0, chunk)
          update(tempArray, 0, chunk)
          len -= chunk
        }
      }
    }
  }
}
