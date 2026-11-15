/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package java.security

import java.nio.ByteBuffer
import java.util.Objects

import org.postgresql.internal.openssl.{NativeDigest, OpenSsl}

/** JDK-shaped `java.security.MessageDigest` for Scala Native (missing from
  * javalib), backed by OpenSSL libcrypto.
  *
  * Supported algorithms (case-insensitive, with the JDK aliases): MD5, SHA-1,
  * SHA-224, SHA-256, SHA-384, SHA-512, SHA-512/224, SHA-512/256, SHA3-224,
  * SHA3-256, SHA3-384, SHA3-512.
  *
  * As on the JDK, a digest is reset to its initial state after `digest()`
  * completes, and `getAlgorithm()` returns the name passed to `getInstance`.
  */
abstract class MessageDigest protected (algorithm: String)
    extends MessageDigestSpi {

  // The state of this digest
  private var state: Int = MessageDigest.INITIAL

  /** The name of the algorithm, as given to `getInstance`. */
  def getAlgorithm(): String = algorithm

  /** The length of the digest in bytes, or 0 if not supported. */
  final def getDigestLength(): Int = {
    val digestLen = engineGetDigestLength()
    if (digestLen == 0) {
      try {
        val md = clone().asInstanceOf[MessageDigest]
        val digest = md.digest()
        digest.length
      } catch {
        case _: CloneNotSupportedException => digestLen
      }
    } else digestLen
  }

  /** Updates the digest using the specified byte. */
  def update(input: Byte): Unit = {
    engineUpdate(input)
    state = MessageDigest.IN_PROGRESS
  }

  /** Updates the digest using `len` bytes of `input` starting at `offset`. */
  def update(input: Array[Byte], offset: Int, len: Int): Unit = {
    if (input == null) {
      throw new IllegalArgumentException("No input buffer given")
    }
    if (input.length - offset < len) {
      throw new IllegalArgumentException("Input buffer too short")
    }
    if (offset < 0 || len < 0) {
      throw new ArrayIndexOutOfBoundsException(
        s"Range [$offset, $offset + $len) out of bounds for length ${input.length}"
      )
    }
    engineUpdate(input, offset, len)
    state = MessageDigest.IN_PROGRESS
  }

  /** Updates the digest using all of `input`. */
  def update(input: Array[Byte]): Unit = {
    engineUpdate(input, 0, input.length)
    state = MessageDigest.IN_PROGRESS
  }

  /** Updates the digest using the remaining bytes of `input`. */
  final def update(input: ByteBuffer): Unit = {
    if (input == null) {
      throw new NullPointerException()
    }
    engineUpdate(input)
    state = MessageDigest.IN_PROGRESS
  }

  /** Completes the hash computation; the digest is reset afterwards. */
  def digest(): Array[Byte] = {
    /* Resetting is the responsibility of implementors. */
    val result = engineDigest()
    state = MessageDigest.INITIAL
    result
  }

  /** Completes the hash computation into `buf`; the digest is reset afterwards.
    *
    * @return
    *   the number of bytes placed into `buf`
    */
  @throws[DigestException]
  def digest(buf: Array[Byte], offset: Int, len: Int): Int = {
    if (buf == null) {
      throw new IllegalArgumentException("No output buffer given")
    }
    if (buf.length - offset < len) {
      throw new IllegalArgumentException(
        "Output buffer too small for specified offset and length"
      )
    }
    val numBytes = engineDigest(buf, offset, len)
    state = MessageDigest.INITIAL
    numBytes
  }

  /** Updates with `input`, then completes the hash computation. */
  def digest(input: Array[Byte]): Array[Byte] = {
    update(input)
    digest()
  }

  /** Resets the digest for further use. */
  def reset(): Unit = {
    engineReset()
    state = MessageDigest.INITIAL
  }

  override def toString(): String =
    algorithm + " Message Digest from " + MessageDigest.PROVIDER_NAME + ", " +
      (if (state == MessageDigest.INITIAL) "<initialized>"
       else "<in progress>") +
      System.lineSeparator()

  /** Returns a clone if the implementation is cloneable. */
  @throws[CloneNotSupportedException]
  override def clone(): AnyRef =
    if (this.isInstanceOf[Cloneable]) super.clone()
    else throw new CloneNotSupportedException()

  private[security] def copyStateFrom(that: MessageDigest): Unit =
    state = that.state
}

object MessageDigest {

  private final val INITIAL = 0
  private final val IN_PROGRESS = 1

  private final val PROVIDER_NAME = "SUN"

  /** Returns a MessageDigest implementing the specified digest algorithm.
    *
    * @throws NoSuchAlgorithmException
    *   if the algorithm is not supported
    */
  @throws[NoSuchAlgorithmException]
  def getInstance(algorithm: String): MessageDigest = {
    Objects.requireNonNull(algorithm, "null algorithm name")
    val md = OpenSsl.digest(algorithm)
    if (md == null) {
      throw new NoSuchAlgorithmException(
        algorithm + " MessageDigest not available"
      )
    }
    new OpenSslMessageDigest(algorithm, new NativeDigest(md))
  }

  /** Returns a MessageDigest from the named provider. Only the JDK's `SUN`
    * provider name is recognised; it maps to the OpenSSL implementation.
    */
  @throws[NoSuchAlgorithmException]
  @throws[NoSuchProviderException]
  def getInstance(algorithm: String, provider: String): MessageDigest = {
    Objects.requireNonNull(algorithm, "null algorithm name")
    if (provider == null || provider.isEmpty()) {
      throw new IllegalArgumentException("missing provider")
    }
    if (provider != PROVIDER_NAME) {
      throw new NoSuchProviderException("no such provider: " + provider)
    }
    if (OpenSsl.digest(algorithm) == null) {
      throw new NoSuchAlgorithmException(
        "no such algorithm: " + algorithm + " for provider " + provider
      )
    }
    getInstance(algorithm)
  }

  /** Compares two digests for equality in time that depends only on the length
    * of `digestb`, not on the contents.
    */
  def isEqual(digesta: Array[Byte], digestb: Array[Byte]): Boolean = {
    if (digesta eq digestb) true
    else if (digesta == null || digestb == null) false
    else {
      val lenA = digesta.length
      val lenB = digestb.length

      if (lenB == 0) lenA == 0
      else {
        var result = 0
        result |= lenA - lenB

        // time-constant comparison
        var i = 0
        while (i < lenA) {
          // If i >= lenB, indexB is 0; otherwise, i.
          val indexB = ((i - lenB) >>> 31) * i
          result |= digesta(i) ^ digestb(indexB)
          i += 1
        }
        result == 0
      }
    }
  }

  /** The OpenSSL-backed implementation returned by `getInstance`. */
  private final class OpenSslMessageDigest(
      algorithm: String,
      native: NativeDigest
  ) extends MessageDigest(algorithm)
      with Cloneable {

    override protected def engineGetDigestLength(): Int = native.length

    override protected def engineUpdate(input: Byte): Unit =
      native.update(Array(input), 0, 1)

    override protected def engineUpdate(
        input: Array[Byte],
        offset: Int,
        len: Int
    ): Unit = native.update(input, offset, len)

    override protected def engineDigest(): Array[Byte] = {
      val out = new Array[Byte](native.length)
      native.finish(out, 0)
      out
    }

    override protected def engineReset(): Unit = native.reset()

    override def clone(): AnyRef = {
      val that = new OpenSslMessageDigest(algorithm, native.copy())
      that.copyStateFrom(this)
      that
    }
  }
}
