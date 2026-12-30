/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common

import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.util.ArrayList
import java.util.Collections
import java.util.HashMap
import java.util.List
import java.util.Map

import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.SecretKeySpec

import com.ongres.scram.common.exception.ScramRuntimeException
import com.ongres.scram.common.util.Preconditions.checkNotNull
import com.ongres.scram.common.util.Preconditions.gt0

/** SCRAM Mechanisms supported by this library. At least, {@code SCRAM-SHA-1}
  * and {@code SCRAM-SHA-256} are provided, since both the hash and the HMAC
  * implementations are provided by the Java JDK version 8 or greater.
  *
  * <p>{@link java.security.MessageDigest}: "Every implementation of the Java
  * platform is required to support the following standard MessageDigest
  * algorithms: {@code SHA-1}, {@code SHA-256}".
  *
  * <p>{@link javax.crypto.Mac}: "Every implementation of the Java platform is
  * required to support the following standard Mac algorithms: {@code HmacSHA1},
  * {@code HmacSHA256}".
  *
  * @see
  *   <a
  *   href="https://www.iana.org/assignments/sasl-mechanisms/sasl-mechanisms.xhtml#scram">
  *   SASL SCRAM Family Mechanisms</a>
  */
enum ScramMechanism(
    name0: String,
    hashAlgorithmName0: String,
    keyLength0: Int,
    hmacAlgorithmName0: String,
    iterationCount0: Int
) extends java.lang.Enum[ScramMechanism] {

  /** SCRAM-SHA-1 mechanism, defined in RFC-5802.
    */
  case SCRAM_SHA_1
      extends ScramMechanism("SCRAM-SHA-1", "SHA-1", 160, "HmacSHA1", 4096)

  /** SCRAM-SHA-1-PLUS mechanism, defined in RFC-5802.
    */
  case SCRAM_SHA_1_PLUS
      extends ScramMechanism("SCRAM-SHA-1-PLUS", "SHA-1", 160, "HmacSHA1", 4096)

  /** SCRAM-SHA-224 mechanism, not defined in an RFC.
    */
  case SCRAM_SHA_224
      extends ScramMechanism(
        "SCRAM-SHA-224",
        "SHA-224",
        224,
        "HmacSHA224",
        4096
      )

  /** SCRAM-SHA-224-PLUS mechanism, not defined in an RFC.
    */
  case SCRAM_SHA_224_PLUS
      extends ScramMechanism(
        "SCRAM-SHA-224-PLUS",
        "SHA-224",
        224,
        "HmacSHA224",
        4096
      )

  /** SCRAM-SHA-256 mechanism, defined in RFC-7677.
    */
  case SCRAM_SHA_256
      extends ScramMechanism(
        "SCRAM-SHA-256",
        "SHA-256",
        256,
        "HmacSHA256",
        4096
      )

  /** SCRAM-SHA-256-PLUS mechanism, defined in RFC-7677.
    */
  case SCRAM_SHA_256_PLUS
      extends ScramMechanism(
        "SCRAM-SHA-256-PLUS",
        "SHA-256",
        256,
        "HmacSHA256",
        4096
      )

  /** SCRAM-SHA-384 mechanism, not defined in an RFC.
    */
  case SCRAM_SHA_384
      extends ScramMechanism(
        "SCRAM-SHA-384",
        "SHA-384",
        384,
        "HmacSHA384",
        4096
      )

  /** SCRAM-SHA-384-PLUS mechanism, not defined in an RFC.
    */
  case SCRAM_SHA_384_PLUS
      extends ScramMechanism(
        "SCRAM-SHA-384-PLUS",
        "SHA-384",
        384,
        "HmacSHA384",
        4096
      )

  /** SCRAM-SHA-512 mechanism.
    */
  case SCRAM_SHA_512
      extends ScramMechanism(
        "SCRAM-SHA-512",
        "SHA-512",
        512,
        "HmacSHA512",
        10000
      )

  /** SCRAM-SHA-512-PLUS mechanism.
    */
  case SCRAM_SHA_512_PLUS
      extends ScramMechanism(
        "SCRAM-SHA-512-PLUS",
        "SHA-512",
        512,
        "HmacSHA512",
        10000
      )

  private val mechanismName: String = checkNotNull(name0, "name")
  private val hashAlgorithmName: String =
    checkNotNull(hashAlgorithmName0, "hashAlgorithmName")
  private val keyLength: Int = gt0(keyLength0, "keyLength")
  private val hmacAlgorithmName: String =
    checkNotNull(hmacAlgorithmName0, "hmacAlgorithmName")
  private val keyFactoryAlgorithmName: String =
    "PBKDF2With" + hmacAlgorithmName0
  private val channelBinding: Boolean = name0.endsWith("-PLUS")
  private val iterationCount: Int = gt0(iterationCount0, "iterationCount")

  /** Method that returns the name of the hash algorithm. It is protected since
    * should be of no interest for direct users. The instance is supposed to
    * provide abstractions over the algorithm names, and are not meant to be
    * directly exposed.
    *
    * @return
    *   The name of the hash algorithm
    */
  private[common] def getHashAlgorithmName(): String = {
    hashAlgorithmName
  }

  /** Method that returns the name of the HMAC algorithm. It is protected since
    * should be of no interest for direct users. The instance is supposed to
    * provide abstractions over the algorithm names, and are not meant to be
    * directly exposed.
    *
    * @return
    *   The name of the HMAC algorithm
    */
  private[common] def getHmacAlgorithmName(): String = {
    hmacAlgorithmName
  }

  /** The name of the mechanism.
    *
    * <p>Must be a value registered under IANA: <a
    * href="https://www.iana.org/assignments/sasl-mechanisms/sasl-mechanisms.xhtml#scram">
    * SASL SCRAM Family Mechanisms</a>
    *
    * @return
    *   The mechanism name
    */
  def getName(): String = {
    mechanismName
  }

  /** The mechanism {@code -PLUS} require channel binding.
    *
    * @return
    *   true if the mechanism requires channel binding
    */
  def isPlus(): Boolean = {
    channelBinding
  }

  /** Returns the length of the key length of the algorithm.
    *
    * @return
    *   The length (in bits)
    */
  private[common] def getKeyLength(): Int = {
    keyLength
  }

  private[common] def getIterationCount(): Int = {
    iterationCount
  }

  /** Calculate a message digest, according to the algorithm of the SCRAM
    * mechanism.
    *
    * @param message
    *   the message
    * @return
    *   The calculated message digest
    * @throws ScramRuntimeException
    *   If the algorithm is not provided by current JVM or any included
    *   implementations
    */
  private[common] def digest(message: Array[Byte]): Array[Byte] = {
    try {
      MessageDigest.getInstance(hashAlgorithmName).digest(message)
    } catch {
      case e: NoSuchAlgorithmException =>
        throw new ScramRuntimeException(
          "Hash algorithm " + hashAlgorithmName + " not present in current JVM",
          e
        )
    }
  }

  /** Calculate the hmac of a key and a message, according to the algorithm of
    * the SCRAM mechanism.
    *
    * @param key
    *   the key
    * @param message
    *   the message
    * @return
    *   The calculated message hmac instance
    * @throws ScramRuntimeException
    *   If the algorithm is not provided by current JVM or any included
    *   implementations
    */
  private[common] def hmac(
      key: Array[Byte],
      message: Array[Byte]
  ): Array[Byte] = {
    try {
      CryptoUtil.hmac(
        new SecretKeySpec(key, hmacAlgorithmName),
        Mac.getInstance(hmacAlgorithmName),
        message
      )
    } catch {
      case e: NoSuchAlgorithmException =>
        throw new ScramRuntimeException(
          "HMAC algorithm " + hmacAlgorithmName + " not present in current JVM",
          e
        )
    }
  }

  /** Compute the salted password.
    *
    * @param stringPreparation
    *   Type of preparation to perform in the string
    * @param password
    *   Password used
    * @param salt
    *   Salt used
    * @param iterationCount
    *   Number of iterations
    * @return
    *   The salted password
    * @throws ScramRuntimeException
    *   If the algorithm is not provided by current JVM or any included
    *   implementations
    */
  private[common] def saltedPassword(
      stringPreparation: StringPreparation,
      password: Array[Char],
      salt: Array[Byte],
      iterationCount: Int
  ): Array[Byte] = {
    val normalizedPassword = stringPreparation.normalize(password)
    try {
      CryptoUtil.hi(
        SecretKeyFactory.getInstance(keyFactoryAlgorithmName),
        keyLength,
        normalizedPassword,
        salt,
        iterationCount
      )
    } catch {
      case ex: NoSuchAlgorithmException =>
        throw new ScramRuntimeException(
          "Unsupported " + keyFactoryAlgorithmName + " for " + mechanismName,
          ex
        )
    }
  }

}

object ScramMechanism {

  // Java builds these with `Arrays.stream(values()).filter(..).collect(toMap(..))` wrapped in
  // `Collections.unmodifiableMap` / `unmodifiableList`; the same maps are built with explicit
  // loops. They are lazy because Scala 3 enum companions initialise their own members alongside
  // the enum cases; the observable content (and the unmodifiable wrappers) are the same.
  private lazy val BY_NAME_MAPPING: Map[String, ScramMechanism] = {
    val map = new HashMap[String, ScramMechanism]()
    for (mechanism <- values) {
      if (isAlgorithmSupported(mechanism)) {
        if (map.put(mechanism.getName(), mechanism) != null) {
          throw new IllegalStateException(
            "Duplicate key " + mechanism.getName()
          )
        }
      }
    }
    Collections.unmodifiableMap(map)
  }
  private lazy val SUPPORTED_MECHANISMS: List[String] =
    Collections.unmodifiableList(
      new ArrayList[String](BY_NAME_MAPPING.keySet())
    )

  /** Gets a SCRAM mechanism given its standard IANA name, supported by the Java
    * security provider.
    *
    * @apiNote
    *   This will get only the mechanims supported by the Java security
    *   provider, if the configured security provider lacks the algorithm this
    *   method will return {@code null}.
    *
    * @param name
    *   The standard IANA full name of the mechanism.
    * @return
    *   An instance that contains the ScramMechanism if it was found, or null
    *   otherwise.
    */
  def byName(name: String): ScramMechanism = {
    BY_NAME_MAPPING.get(checkNotNull(name, "name"))
  }

  /** List all the supported SCRAM mechanisms by this client implementation.
    *
    * @return
    *   A unmodifiable list of the IANA-registered, SCRAM supported mechanisms
    */
  def supportedMechanisms(): List[String] = {
    Collections.unmodifiableList(SUPPORTED_MECHANISMS)
  }

  private def isAlgorithmSupported(mechanism: ScramMechanism): Boolean = {
    try {
      MessageDigest.getInstance(mechanism.hashAlgorithmName)
      Mac.getInstance(mechanism.hmacAlgorithmName)
      SecretKeyFactory.getInstance(mechanism.keyFactoryAlgorithmName)
      true
    } catch {
      case _: NoSuchAlgorithmException => false
    }
  }

}
