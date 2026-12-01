/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.sspi

import org.postgresql.core.PGStream
import org.postgresql.util.{PSQLException, PSQLState}

import java.io.IOException
import java.sql.SQLException
import java.util.logging.{Level, Logger}

/** Use Waffle-JNI to support SSPI authentication when PgJDBC is running on a
  * Windows client and talking to a Windows server.
  *
  * SSPI is not supported on a non-Windows client.
  *
  * In the Scala Native reimplementation, libpq handles SSPI authentication
  * natively, so this class is a stub that preserves the original API surface.
  */
class SSPIClient(
    pgStream: PGStream,
    spnServiceClass: String,
    enableNegotiate: Boolean
) extends ISSPIClient {

  private val LOGGER: Logger = Logger.getLogger(classOf[SSPIClient].getName)

  private val effectiveSpnServiceClass: String =
    if (spnServiceClass == null || spnServiceClass.isEmpty)
      SSPIClient.SSPI_DEFAULT_SPN_SERVICE_CLASS
    else spnServiceClass

  /** Test whether we can attempt SSPI authentication. In the Scala Native
    * driver, SSPI is not supported directly (libpq handles it), so this always
    * returns false.
    *
    * @return
    *   false always
    */
  override def isSSPISupported(): Boolean = {
    LOGGER.log(
      Level.FINE,
      "SSPI not supported: Scala Native driver uses libpq for authentication"
    )
    false
  }

  /** @throws PSQLException
    *   always, since libpq handles SSPI natively
    */
  @throws[SQLException]
  @throws[IOException]
  override def startSSPI(): Unit = {
    throw new PSQLException(
      "SSPI authentication is handled natively by libpq in the Scala Native driver",
      PSQLState.NOT_IMPLEMENTED
    )
  }

  /** @throws PSQLException
    *   always, since libpq handles SSPI natively
    */
  @throws[SQLException]
  @throws[IOException]
  override def continueSSPI(msgLength: Int): Unit = {
    throw new PSQLException(
      "SSPI authentication is handled natively by libpq in the Scala Native driver",
      PSQLState.NOT_IMPLEMENTED
    )
  }

  override def dispose(): Unit = {
    // Nothing to clean up in the Scala Native stub
  }
}

object SSPIClient {
  val SSPI_DEFAULT_SPN_SERVICE_CLASS: String = "POSTGRES"
}
