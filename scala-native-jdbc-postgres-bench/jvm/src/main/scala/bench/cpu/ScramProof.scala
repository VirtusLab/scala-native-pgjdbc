/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package bench.cpu

import org.postgresql.shaded.com.ongres.scram.common.{ScramFunctions, ScramMechanism, StringPreparation}

/** The SCRAM-SHA-256 client proof, as the driver computes it during authentication. One file per platform:
  * pgjdbc shades the ongres SCRAM library into its own package.
  */
object ScramProof {
  def compute(password: Array[Char], salt: Array[Byte], iterations: Int, authMessage: String): Array[Byte] = {
    val m = ScramMechanism.SCRAM_SHA_256
    val salted =
      ScramFunctions.saltedPassword(m, StringPreparation.POSTGRESQL_PREPARATION, password, salt, iterations)
    val clientKey = ScramFunctions.clientKey(m, salted)
    val storedKey = ScramFunctions.storedKey(m, clientKey)
    ScramFunctions.clientProof(clientKey, ScramFunctions.clientSignature(m, storedKey, authMessage))
  }
}
