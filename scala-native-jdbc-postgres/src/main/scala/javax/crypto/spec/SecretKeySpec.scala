/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.crypto.spec

import java.security.MessageDigest
import java.security.spec.KeySpec
import java.util.{Arrays, Locale}

import javax.crypto.SecretKey

/** JDK-shaped `javax.crypto.spec.SecretKeySpec` for Scala Native (missing from
  * javalib). Specifies a secret key in a provider-independent fashion, from raw
  * key bytes.
  */
class SecretKeySpec private (algorithm: String, key: Array[Byte])
    extends KeySpec
    with SecretKey {

  /** Constructs a secret key from the given byte array (copied).
    *
    * @throws IllegalArgumentException
    *   if `algorithm` or `key` is null, or `key` is empty
    */
  def this(key: Array[Byte], algorithm: String) =
    this(algorithm, SecretKeySpec.checked(key, algorithm).clone())

  /** Constructs a secret key from `len` bytes of `key` starting at `offset`.
    *
    * @throws IllegalArgumentException
    *   if `algorithm` or `key` is null, `key` is empty, or offset/len do not
    *   fit `key`
    * @throws ArrayIndexOutOfBoundsException
    *   if `len` is negative
    */
  def this(key: Array[Byte], offset: Int, len: Int, algorithm: String) =
    this(algorithm, SecretKeySpec.checkedRange(key, offset, len, algorithm))

  /** The name of the algorithm associated with this secret key. */
  def getAlgorithm(): String = algorithm

  /** Always `RAW`. */
  def getFormat(): String = "RAW"

  /** A copy of the key material. */
  def getEncoded(): Array[Byte] = key.clone()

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
    if (algorithm.equalsIgnoreCase("TripleDES")) {
      retval ^ "desede".hashCode()
    } else {
      retval ^ algorithm.toLowerCase(Locale.ENGLISH).hashCode()
    }
  }

  /** Tests for equality between the specified object and this object. Two
    * SecretKeySpec objects are considered equal if they are both SecretKey
    * instances which have the same case-insensitive algorithm name and key
    * encoding.
    */
  override def equals(obj: Any): Boolean = obj match {
    case that: AnyRef if this eq that => true
    case that: SecretKey              =>
      val thatAlg = that.getAlgorithm()
      if (
        !thatAlg.equalsIgnoreCase(algorithm) &&
        (!thatAlg.equalsIgnoreCase("DESede") ||
          !algorithm.equalsIgnoreCase("TripleDES")) &&
        (!thatAlg.equalsIgnoreCase("TripleDES") ||
          !algorithm.equalsIgnoreCase("DESede"))
      ) {
        false
      } else {
        val thatKey = that.getEncoded()
        try {
          MessageDigest.isEqual(key, thatKey)
        } finally {
          if (thatKey != null) {
            Arrays.fill(thatKey, 0.toByte)
          }
        }
      }
    case _ => false
  }
}

object SecretKeySpec {

  private def checked(key: Array[Byte], algorithm: String): Array[Byte] = {
    if (key == null || algorithm == null) {
      throw new IllegalArgumentException("Missing argument")
    }
    if (key.length == 0) {
      throw new IllegalArgumentException("Empty key")
    }
    key
  }

  private def checkedRange(
      key: Array[Byte],
      offset: Int,
      len: Int,
      algorithm: String
  ): Array[Byte] = {
    checked(key, algorithm)
    if (key.length - offset < len) {
      throw new IllegalArgumentException(
        "Invalid offset/length combination"
      )
    }
    if (len < 0) {
      throw new ArrayIndexOutOfBoundsException("len is negative")
    }
    Arrays.copyOfRange(key, offset, offset + len)
  }
}
