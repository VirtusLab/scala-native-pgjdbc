/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ssl

import org.postgresql.core.PGStream
import org.postgresql.util.{PSQLException, PSQLState}

import java.io.IOException
import java.util.Properties
import java.util.logging.{Level, Logger}

/** Stub implementation. In pgjdbc this handles SSL socket conversion and
  * hostname verification. In our reimplementation, libpq handles SSL natively
  * -- this class should not be used. All methods throw to surface any
  * accidental usage.
  */
object MakeSSL {

  private val LOGGER: Logger = Logger.getLogger(classOf[MakeSSL].getName)

  /** In pgjdbc this converts a regular socket connection to SSL. libpq handles
    * SSL natively, so this is not needed.
    */
  @throws[PSQLException]
  @throws[IOException]
  def convert(stream: PGStream, info: Properties): Unit =
    throw new UnsupportedOperationException(
      "MakeSSL.convert should not be called -- libpq handles SSL natively."
    )
}

/** Companion class to maintain the original type hierarchy (extends
  * ObjectFactory in pgjdbc). Since ObjectFactory is not yet ported and libpq
  * handles SSL natively, this is a minimal stub.
  */
class MakeSSL
