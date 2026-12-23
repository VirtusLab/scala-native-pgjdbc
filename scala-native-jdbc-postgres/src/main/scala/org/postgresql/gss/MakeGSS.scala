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
import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.io.IOException
import java.util.logging.{Level, Logger}

/** Entry point for GSS authentication.
  *
  * Scala Native: GSSAPI is not supported (it needs Kerberos library bindings and org.ietf.jgss), so this class
  * only keeps pgjdbc's API.
  */
object MakeGSS {

  private val LOGGER: Logger = Logger.getLogger(classOf[MakeGSS].getName)

  /** @throws PSQLException
    *   always: GSSAPI is not supported on Scala Native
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
      GT.tr("GSSAPI authentication and encryption are not supported on Scala Native."),
      PSQLState.NOT_IMPLEMENTED
    )
  }
}

/** Companion class to allow classOf[MakeGSS] for logger naming.
  */
private[gss] class MakeGSS
