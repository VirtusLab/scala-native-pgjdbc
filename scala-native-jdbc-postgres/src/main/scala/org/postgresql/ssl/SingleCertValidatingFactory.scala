/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ssl

import java.security.GeneralSecurityException

/** Stub implementation. libpq handles SSL natively in this reimplementation.
  */
class SingleCertValidatingFactory @throws[GeneralSecurityException] (
    sslFactoryArg: String
) extends WrappedFactory {

  private def stub(method: String): Nothing =
    throw new UnsupportedOperationException(
      s"SingleCertValidatingFactory.$method should not be called — libpq handles SSL natively."
    )
}
