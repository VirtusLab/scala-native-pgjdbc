/*
 * Copyright (c) 2008, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.gss

import org.postgresql.core.PGStream
import org.postgresql.util.{PSQLException, PSQLState}

import java.io.IOException
import java.util.logging.{Level, Logger}

/** Entry point for GSS authentication.
  *
  * In the Scala Native reimplementation, libpq handles GSS authentication
  * natively, so this class is a stub that preserves the original API surface.
  */
object MakeGSS {

  private val LOGGER: Logger = Logger.getLogger(classOf[MakeGSS].getName)

  /** Perform GSS authentication. In the Scala Native driver, libpq handles GSS
    * authentication natively at the connection level, so this method should
    * never be called.
    *
    * @throws PSQLException
    *   always, since libpq handles GSS natively
    */
  @throws[IOException]
  @throws[PSQLException]
  def authenticate(
      encrypted: Boolean,
      pgStream: PGStream,
      host: String,
      user: String,
      password: Array[Char] | Null,
      jaasApplicationName: String | Null,
      kerberosServerName: String | Null,
      useSpnego: Boolean,
      jaasLogin: Boolean,
      gssUseDefaultCreds: Boolean,
      logServerErrorDetail: Boolean
  ): Unit = {
    LOGGER.log(Level.FINEST, " <=BE AuthenticationReqGSS")
    throw new PSQLException(
      "GSS authentication is handled natively by libpq in the Scala Native driver",
      PSQLState.NOT_IMPLEMENTED
    )
  }
}

/** Companion class to allow classOf[MakeGSS] for logger naming.
  */
private[gss] class MakeGSS
