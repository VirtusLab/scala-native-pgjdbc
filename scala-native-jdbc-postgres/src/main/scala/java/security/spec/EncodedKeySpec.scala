/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security.spec

/** JDK-shaped `java.security.spec.EncodedKeySpec` for Scala Native (missing from javalib): a key
  * in encoded form. The bytes are copied on construction and on `getEncoded`, as in the JDK (pgjdbc's
  * `PEMKeyManager` wipes its array right after creating the spec).
  */
abstract class EncodedKeySpec(encodedKey: Array[Byte], algorithm: String) extends KeySpec {

  if (algorithm != null && algorithm.isEmpty)
    throw new IllegalArgumentException("algorithm name may not be empty")

  private val encoded: Array[Byte] = encodedKey.clone()

  def this(encodedKey: Array[Byte]) = this(encodedKey, null)

  /** The encoded key. */
  def getEncoded(): Array[Byte] = encoded.clone()

  /** The name of the encoding format. */
  def getFormat(): String

  /** The algorithm name of the key, or null if not specified. */
  def getAlgorithm(): String = algorithm
}
