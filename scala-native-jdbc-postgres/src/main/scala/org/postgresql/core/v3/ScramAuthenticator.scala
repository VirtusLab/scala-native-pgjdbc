/*
 * Copyright (c) 2024, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core.v3

import org.postgresql.core.PGStream
import org.postgresql.util.PSQLException

import java.io.IOException
import java.util.logging.Logger

/** SCRAM authentication handler.
  *
  * In the libpq-backed driver, SCRAM authentication is handled entirely by
  * libpq during connection establishment. This class preserves the API surface
  * but delegates to libpq for actual authentication.
  */
final class ScramAuthenticator(
    password: Array[Char],
    pgStream: PGStream,
    channelBinding: ChannelBinding
) {

  @throws[IOException]
  def handleAuthenticationSASL(): Unit = {
    // In libpq-backed driver, SCRAM-SHA-256 is handled by libpq during PQconnectdb.
    // This method should not be called directly.
    throw new UnsupportedOperationException(
      "SCRAM authentication is handled by libpq. This method should not be called directly."
    )
  }

  @throws[IOException]
  @throws[PSQLException]
  def handleAuthenticationSASLContinue(length: Int): Unit = {
    throw new UnsupportedOperationException(
      "SCRAM authentication is handled by libpq. This method should not be called directly."
    )
  }

  @throws[IOException]
  @throws[PSQLException]
  def handleAuthenticationSASLFinal(length: Int): Unit = {
    throw new UnsupportedOperationException(
      "SCRAM authentication is handled by libpq. This method should not be called directly."
    )
  }
}

object ScramAuthenticator {
  private val LOGGER = Logger.getLogger(classOf[ScramAuthenticator].getName)
}
