/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security.spec

/** JDK-shaped `java.security.spec.PKCS8EncodedKeySpec` for Scala Native (missing from javalib): a
  * private key as a DER `PrivateKeyInfo`.
  */
class PKCS8EncodedKeySpec(encodedKey: Array[Byte], algorithm: String)
    extends EncodedKeySpec(encodedKey, algorithm) {
  def this(encodedKey: Array[Byte]) = this(encodedKey, null)
  override final def getFormat(): String = "PKCS#8"
}
