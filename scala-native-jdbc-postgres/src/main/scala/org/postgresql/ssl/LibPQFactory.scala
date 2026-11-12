/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ssl

import java.util.Properties

/** Stub implementation. In pgjdbc this creates an SSLSocketFactory compatible
  * with libpq behavior. In our reimplementation, libpq handles SSL natively —
  * this class should not be used. All methods throw to surface any accidental
  * usage.
  */
class LibPQFactory(info: Properties) extends WrappedFactory {

  private def stub(method: String): Nothing =
    throw new UnsupportedOperationException(
      s"LibPQFactory.$method should not be called — libpq handles SSL natively."
    )

  def throwKeyManagerException(): Unit = stub("throwKeyManagerException")
}
