/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.crypto

import java.nio.ByteBuffer
import java.security.{InvalidKeyException, Key, NoSuchAlgorithmException}
import java.util.Objects

import org.postgresql.internal.openssl.{NativeHmac, OpenSsl}

/** JDK-shaped `javax.crypto.Mac` for Scala Native (missing from javalib),
  * backed by OpenSSL libcrypto's HMAC (`EVP_MAC`).
  *
  * Supported algorithms (case-insensitive): HmacMD5, HmacSHA1, HmacSHA224,
  * HmacSHA256, HmacSHA384, HmacSHA512, HmacSHA512/224, HmacSHA512/256,
  * HmacSHA3-224, HmacSHA3-256, HmacSHA3-384, HmacSHA3-512.
  *
  * As on the JDK, the MAC must be initialized with a key before use, and
  * `doFinal` resets it to the initialized state (same key) for further use.
  */
class Mac private (native: NativeHmac, algorithm: String) extends Cloneable {

  private var initialized: Boolean = false

  /** The algorithm name, as given to `getInstance`. */
  final def getAlgorithm(): String = algorithm

  /** The length of the MAC in bytes. */
  final def getMacLength(): Int = native.length

  /** Initializes this MAC with the given key.
    *
    * @throws InvalidKeyException
    *   if the key is not a SecretKey with encoded key material
    */
  @throws[InvalidKeyException]
  final def init(key: Key): Unit = {
    // as SunJCE's HmacCore.engineInit
    if (!key.isInstanceOf[SecretKey]) {
      throw new InvalidKeyException("Secret key expected")
    }
    val secret = key.getEncoded()
    if (secret == null) {
      throw new InvalidKeyException("Missing key data")
    }
    native.init(secret)
    java.util.Arrays.fill(secret, 0.toByte)
    initialized = true
  }

  private def checkInitialized(): Unit =
    if (!initialized) {
      throw new IllegalStateException("MAC not initialized")
    }

  /** Processes the given byte. */
  final def update(input: Byte): Unit = {
    checkInitialized()
    native.update(Array(input), 0, 1)
  }

  /** Processes the given array of bytes; a null array is ignored. */
  final def update(input: Array[Byte]): Unit = {
    checkInitialized()
    if (input != null) {
      native.update(input, 0, input.length)
    }
  }

  /** Processes `len` bytes of `input` starting at `offset`; a null array is
    * ignored.
    */
  final def update(input: Array[Byte], offset: Int, len: Int): Unit = {
    checkInitialized()
    if (input != null) {
      if (offset < 0 || len > (input.length - offset) || len < 0) {
        throw new IllegalArgumentException("Bad arguments")
      }
      native.update(input, offset, len)
    }
  }

  /** Processes the remaining bytes of `input`; its position is advanced to its
    * limit.
    */
  final def update(input: ByteBuffer): Unit = {
    checkInitialized()
    if (input == null) {
      throw new IllegalArgumentException("Buffer must not be null")
    }
    OpenSsl.feed(input, (b, off, len) => native.update(b, off, len))
  }

  /** Finishes the MAC operation; the MAC is reset to the initialized state.
    */
  final def doFinal(): Array[Byte] = {
    checkInitialized()
    native.finish()
  }

  /** Finishes the MAC operation into `output` at `outOffset`; the MAC is reset
    * to the initialized state.
    *
    * @throws ShortBufferException
    *   if `output` is too small to hold the result
    */
  @throws[ShortBufferException]
  final def doFinal(output: Array[Byte], outOffset: Int): Unit = {
    checkInitialized()
    val macLen = getMacLength()
    if (output == null || output.length - outOffset < macLen) {
      throw new ShortBufferException("Cannot store MAC in output buffer")
    }
    val mac = doFinal()
    System.arraycopy(mac, 0, output, outOffset, macLen)
  }

  /** Processes `input` and finishes the MAC operation; the MAC is reset to the
    * initialized state.
    */
  final def doFinal(input: Array[Byte]): Array[Byte] = {
    checkInitialized()
    update(input)
    doFinal()
  }

  /** Resets this MAC to the state it had right after `init` (same key). */
  final def reset(): Unit = native.reset()

  /** Returns a clone including the key and any data processed so far. */
  @throws[CloneNotSupportedException]
  override def clone(): AnyRef = {
    val that = new Mac(native.copy(), algorithm)
    that.initialized = initialized
    that
  }
}

object Mac {

  /** Returns a Mac implementing the specified MAC algorithm.
    *
    * @throws NoSuchAlgorithmException
    *   if the algorithm is not supported
    */
  @throws[NoSuchAlgorithmException]
  final def getInstance(algorithm: String): Mac = {
    Objects.requireNonNull(algorithm, "null algorithm name")
    OpenSsl.hmacDigest(algorithm) match {
      case Some((digestName, length)) =>
        new Mac(new NativeHmac(digestName, length), algorithm)
      case None =>
        throw new NoSuchAlgorithmException(
          "Algorithm " + algorithm + " not available"
        )
    }
  }
}
