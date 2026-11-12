/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ssl

import java.util.Properties

/** Stub implementation. libpq handles SSL natively in this reimplementation.
  */
class DefaultJavaSSLFactory(info: Properties) extends WrappedFactory {

  private def stub(method: String): Nothing =
    throw new UnsupportedOperationException(
      s"DefaultJavaSSLFactory.$method should not be called — libpq handles SSL natively."
    )
}
