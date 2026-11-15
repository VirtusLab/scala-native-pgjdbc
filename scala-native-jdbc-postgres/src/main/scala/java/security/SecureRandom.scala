/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package java.security

import java.util.Objects

import org.postgresql.internal.openssl.OpenSsl

/** JDK-shaped `java.security.SecureRandom` for Scala Native (missing from
  * javalib). Every instance draws from OpenSSL's CSPRNG (`RAND_bytes`), which
  * is seeded from the operating system.
  *
  * The JDK algorithm names `NativePRNG` (the default on Unix),
  * `NativePRNGBlocking`, `NativePRNGNonBlocking`, `SHA1PRNG` and `DRBG` are
  * accepted (case-insensitive); they all use the same generator. As with the
  * JDK's `NativePRNG`, seeds passed to `setSeed` or the seed constructor
  * supplement the generator's state and never replace it, so output is never
  * deterministic.
  */
class SecureRandom private (algorithm: String) extends java.util.Random(0L) {

  /** Constructs a secure random number generator using the default algorithm.
    */
  def this() = this("NativePRNG")

  /** Constructs a secure random number generator, supplementing its state with
    * `seed`.
    */
  def this(seed: Array[Byte]) = {
    this("NativePRNG")
    setSeed(seed)
  }

  /** The name of the algorithm implemented by this object. */
  def getAlgorithm(): String = algorithm

  /** Supplements the generator's state with `seed`. */
  def setSeed(seed: Array[Byte]): Unit =
    OpenSsl.seed(Objects.requireNonNull(seed))

  /** Supplements the generator's state with the eight bytes of `seed`. A seed
    * of 0 is ignored, as on the JDK (`java.util.Random`'s constructor calls
    * this method with 0).
    */
  override def setSeed(seed: Long): Unit =
    if (seed != 0L) {
      val b = new Array[Byte](8)
      var i = 0
      while (i < 8) {
        b(i) = (seed >> (56 - 8 * i)).toByte
        i += 1
      }
      OpenSsl.seed(b)
    }

  /** Fills `bytes` with random bytes. */
  override def nextBytes(bytes: Array[Byte]): Unit =
    OpenSsl.randomBytes(Objects.requireNonNull(bytes))

  /** Generates an integer containing `numBits` random bits (right-justified,
    * with leading zeros); the source of every `next*` method of
    * `java.util.Random`.
    */
  override protected final def next(numBits: Int): Int = {
    val numBytes = (numBits + 7) / 8
    val b = new Array[Byte](numBytes)
    var next = 0

    nextBytes(b)
    var i = 0
    while (i < numBytes) {
      next = (next << 8) + (b(i) & 0xff)
      i += 1
    }

    next >>> (numBytes * 8 - numBits)
  }

  /** Returns `numBytes` seed bytes. */
  def generateSeed(numBytes: Int): Array[Byte] = {
    if (numBytes < 0) {
      throw new IllegalArgumentException("numBytes cannot be negative")
    }
    val b = new Array[Byte](numBytes)
    OpenSsl.randomBytes(b)
    b
  }

  override def toString(): String = algorithm
}

object SecureRandom {

  private final val PROVIDER_NAME = "SUN"

  /** Returns a SecureRandom implementing the specified algorithm.
    *
    * @throws NoSuchAlgorithmException
    *   if the algorithm is not supported
    */
  @throws[NoSuchAlgorithmException]
  def getInstance(algorithm: String): SecureRandom = {
    Objects.requireNonNull(algorithm, "null algorithm name")
    OpenSsl.secureRandomAlgorithm(algorithm) match {
      case Some(_) => new SecureRandom(algorithm)
      case None    =>
        throw new NoSuchAlgorithmException(
          algorithm + " SecureRandom not available"
        )
    }
  }

  /** Returns a SecureRandom from the named provider. Only the JDK's `SUN`
    * provider name is recognised.
    */
  @throws[NoSuchAlgorithmException]
  @throws[NoSuchProviderException]
  def getInstance(algorithm: String, provider: String): SecureRandom = {
    Objects.requireNonNull(algorithm, "null algorithm name")
    if (provider == null || provider.isEmpty()) {
      throw new IllegalArgumentException("missing provider")
    }
    if (provider != PROVIDER_NAME) {
      throw new NoSuchProviderException("no such provider: " + provider)
    }
    if (OpenSsl.secureRandomAlgorithm(algorithm).isEmpty) {
      throw new NoSuchAlgorithmException(
        "no such algorithm: " + algorithm + " for provider " + provider
      )
    }
    new SecureRandom(algorithm)
  }

  /** Returns a strong SecureRandom (the JDK default on Unix is
    * `NativePRNGBlocking`).
    */
  @throws[NoSuchAlgorithmException]
  def getInstanceStrong(): SecureRandom = getInstance("NativePRNGBlocking")

  /** Returns `numBytes` seed bytes. */
  def getSeed(numBytes: Int): Array[Byte] =
    new SecureRandom().generateSeed(numBytes)
}
