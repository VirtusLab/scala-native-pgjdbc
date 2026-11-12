/*
 * Copyright (c) 2019, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ssl

import org.postgresql.util.PSQLException

import javax.security.auth.callback.CallbackHandler

/** Stub implementation. libpq handles SSL natively in this reimplementation.
  */
class PKCS12KeyManager @throws[PSQLException] (
    pkcsFile: String,
    cbh: CallbackHandler
) extends BaseX509KeyManager {

  private def stub(method: String): Nothing =
    throw new UnsupportedOperationException(
      s"PKCS12KeyManager.$method should not be called — libpq handles SSL natively."
    )
}
