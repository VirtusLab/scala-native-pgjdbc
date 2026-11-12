/*
 * Copyright (c) 2025, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ssl

/** Stub implementation. libpq handles SSL natively in this reimplementation.
  */
class PEMKeyManager(
    pemKeyPath: String,
    pemCertsPath: String,
    keyAlgorithm: String
) extends BaseX509KeyManager {

  private def stub(method: String): Nothing =
    throw new UnsupportedOperationException(
      s"PEMKeyManager.$method should not be called — libpq handles SSL natively."
    )
}
