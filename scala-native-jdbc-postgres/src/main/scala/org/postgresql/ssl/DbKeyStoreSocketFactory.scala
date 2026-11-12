/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ssl

import java.io.InputStream

/** Stub implementation. libpq handles SSL natively in this reimplementation.
  */
abstract class DbKeyStoreSocketFactory extends WrappedFactory {

  private def stub(method: String): Nothing =
    throw new UnsupportedOperationException(
      s"DbKeyStoreSocketFactory.$method should not be called — libpq handles SSL natively."
    )

  @throws[DbKeyStoreSocketFactory.DbKeyStoreSocketException]
  def getKeyStoreStream(): InputStream

  def getKeyStorePassword(): Array[Char]
}

object DbKeyStoreSocketFactory {
  class DbKeyStoreSocketException(message: String) extends Exception(message)
}
