/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security.spec

/** JDK-shaped `java.security.spec.X509EncodedKeySpec` for Scala Native (missing from javalib): a
  * public key as a DER `SubjectPublicKeyInfo`.
  */
class X509EncodedKeySpec(encodedKey: Array[Byte], algorithm: String)
    extends EncodedKeySpec(encodedKey, algorithm) {
  def this(encodedKey: Array[Byte]) = this(encodedKey, null)
  override final def getFormat(): String = "X.509"
}
