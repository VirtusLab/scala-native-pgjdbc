/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security

import java.io.IOException
import java.util.Objects

import org.postgresql.internal.openssl.{Der, PbeAlgorithms}

/** JDK-shaped `java.security.AlgorithmParameters` for Scala Native (missing from javalib).
  *
  * Scala Native: holds the DER encoding of the parameters of a PBE algorithm, the only use in the
  * driver (`EncryptedPrivateKeyInfo.getAlgParameters`, passed to the PBE `Cipher`). Parameter specs
  * are not supported.
  */
class AlgorithmParameters private (algorithm: String) {

  private var encoded: Array[Byte] = null

  final def getAlgorithm(): String = algorithm

  final def getProvider(): String = "SunJCE"

  @throws[IOException]
  final def init(params: Array[Byte]): Unit = {
    if (encoded != null) throw new IOException("already initialized")
    Der.read(params)
    encoded = params.clone()
  }

  @throws[IOException]
  final def init(params: Array[Byte], format: String): Unit = init(params)

  @throws[IOException]
  final def getEncoded(): Array[Byte] = {
    if (encoded == null) throw new IOException("not initialized")
    encoded.clone()
  }

  @throws[IOException]
  final def getEncoded(format: String): Array[Byte] = getEncoded()

  override final def toString(): String =
    if (encoded == null) null
    else if (algorithm.equalsIgnoreCase("PBES2")) PbeAlgorithms.name("1.2.840.113549.1.5.13", encoded)
    else algorithm + " parameters"
}

object AlgorithmParameters {

  @throws[NoSuchAlgorithmException]
  def getInstance(algorithm: String): AlgorithmParameters = {
    Objects.requireNonNull(algorithm, "null algorithm name")
    if (!PbeAlgorithms.isPbe(algorithm))
      throw new NoSuchAlgorithmException(algorithm + " AlgorithmParameters not available")
    new AlgorithmParameters(algorithm)
  }
}
