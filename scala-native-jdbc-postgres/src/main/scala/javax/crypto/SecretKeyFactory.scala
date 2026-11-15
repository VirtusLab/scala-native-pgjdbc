/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.crypto

import java.security.{MessageDigest, NoSuchAlgorithmException}
import java.security.spec.{InvalidKeySpecException, KeySpec}
import java.util.{Arrays, Locale, Objects}

import javax.crypto.interfaces.PBEKey
import javax.crypto.spec.PBEKeySpec

import scala.scalanative.unsafe.Ptr

import org.postgresql.internal.openssl.OpenSsl

/** JDK-shaped `javax.crypto.SecretKeyFactory` for Scala Native (missing from
  * javalib), backed by OpenSSL libcrypto's `PKCS5_PBKDF2_HMAC`.
  *
  * Supported algorithms (case-insensitive): PBKDF2WithHmacSHA1,
  * PBKDF2WithHmacSHA224, PBKDF2WithHmacSHA256, PBKDF2WithHmacSHA384,
  * PBKDF2WithHmacSHA512. Keys are generated from a [[PBEKeySpec]]; as with the
  * JDK, the password is encoded as UTF-8 and the key length is given in bits.
  */
class SecretKeyFactory private (
    algorithm: String,
    prfAlgorithm: String,
    md: Ptr[Byte]
) {

  /** The algorithm name, as given to `getInstance`. */
  final def getAlgorithm(): String = algorithm

  /** Generates a SecretKey from the provided key specification.
    *
    * @throws InvalidKeySpecException
    *   if `keySpec` is not a PBEKeySpec, or lacks a salt, iteration count or
    *   key length
    */
  @throws[InvalidKeySpecException]
  final def generateSecret(keySpec: KeySpec): SecretKey = keySpec match {
    case ks: PBEKeySpec => SecretKeyFactory.pbkdf2Key(ks, prfAlgorithm, md)
    case _ => throw new InvalidKeySpecException("Only PBEKeySpec is accepted")
  }
}

object SecretKeyFactory {

  /** Returns a SecretKeyFactory for the specified algorithm.
    *
    * @throws NoSuchAlgorithmException
    *   if the algorithm is not supported
    */
  @throws[NoSuchAlgorithmException]
  final def getInstance(algorithm: String): SecretKeyFactory = {
    Objects.requireNonNull(algorithm, "null algorithm name")
    OpenSsl.pbkdf2Prf(algorithm) match {
      case Some((prf, md)) => new SecretKeyFactory(algorithm, prf, md)
      case None            =>
        throw new NoSuchAlgorithmException(
          algorithm + " SecretKeyFactory not available"
        )
    }
  }

  /** Derives a key the way SunJCE's `PBKDF2KeyImpl` does. */
  private def pbkdf2Key(
      keySpec: PBEKeySpec,
      prfAlgorithm: String,
      md: Ptr[Byte]
  ): PBKDF2Key = {
    val passwd = keySpec.getPassword()
    val password =
      if (passwd == null) new Array[Char](0) else passwd.clone()
    val passwdBytes = OpenSsl.passwordBytes(password)
    // remove local copies
    if (passwd != null) Arrays.fill(passwd, '\u0000')

    try {
      val salt = keySpec.getSalt()
      if (salt == null) {
        throw new InvalidKeySpecException("Salt not found")
      }
      val iterCount = keySpec.getIterationCount()
      if (iterCount == 0) {
        throw new InvalidKeySpecException("Iteration count not found")
      } else if (iterCount < 0) {
        throw new InvalidKeySpecException("Iteration count is negative")
      }
      val keyLength = keySpec.getKeyLength()
      if (keyLength == 0) {
        throw new InvalidKeySpecException("Key length not found")
      } else if (keyLength < 0) {
        throw new InvalidKeySpecException("Key length is negative")
      }
      val key =
        OpenSsl.pbkdf2(md, passwdBytes, salt, iterCount, keyLength / 8)
      new PBKDF2Key(
        "PBKDF2With" + prfAlgorithm,
        password,
        salt,
        iterCount,
        key
      )
    } finally {
      Arrays.fill(passwdBytes, 0.toByte)
    }
  }

  /** A PBKDF2-derived key, like SunJCE's `PBKDF2KeyImpl`. */
  private final class PBKDF2Key(
      algorithm: String,
      passwd: Array[Char],
      salt: Array[Byte],
      iterCount: Int,
      key: Array[Byte]
  ) extends PBEKey {

    def getEncoded(): Array[Byte] = key.clone()

    def getAlgorithm(): String = algorithm

    def getIterationCount(): Int = iterCount

    def getPassword(): Array[Char] = passwd.clone()

    def getSalt(): Array[Byte] = salt.clone()

    def getFormat(): String = "RAW"

    /** Calculates a hash code value for the object. Objects that are equal will
      * also have the same hashcode.
      */
    override def hashCode(): Int = {
      var retval = 0
      var i = 1
      while (i < key.length) {
        retval += key(i) * i
        i += 1
      }
      retval ^ getAlgorithm().toLowerCase(Locale.ENGLISH).hashCode()
    }

    override def equals(obj: Any): Boolean = obj match {
      case that: AnyRef if this eq that => true
      case that: SecretKey              =>
        if (!that.getAlgorithm().equalsIgnoreCase(getAlgorithm())) false
        else if (!that.getFormat().equalsIgnoreCase("RAW")) false
        else {
          val thatEncoded = that.getEncoded()
          val ret = MessageDigest.isEqual(key, thatEncoded)
          if (thatEncoded != null) Arrays.fill(thatEncoded, 0.toByte)
          ret
        }
      case _ => false
    }
  }
}
