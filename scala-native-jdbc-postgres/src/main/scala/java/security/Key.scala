/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security

/** JDK-shaped `java.security.Key` for Scala Native (missing from javalib).
  *
  * The top-level interface for all keys.
  */
trait Key extends java.io.Serializable {

  /** The standard algorithm name for this key. */
  def getAlgorithm(): String

  /** The name of the primary encoding format of this key, or null. */
  def getFormat(): String

  /** The key in its primary encoding format, or null. */
  def getEncoded(): Array[Byte]
}
