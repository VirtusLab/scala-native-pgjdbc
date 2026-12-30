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
import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.io.IOException
import java.sql.SQLException
import java.util.logging.{Level, Logger}

/** Use Waffle-JNI to support SSPI authentication when PgJDBC is running on a
  * Windows client and talking to a Windows server.
  *
  * SSPI is not supported on a non-Windows client.
  *
  * Scala Native: SSPI is not supported (it needs Windows library bindings), so this class only keeps pgjdbc's API.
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

  /** Test whether we can attempt SSPI authentication. Scala Native: SSPI is not supported, so this is always false.
    *
    * @return
    *   false always
    */
  override def isSSPISupported(): Boolean = {
    LOGGER.log(Level.FINE, "SSPI is not supported on Scala Native")
    false
  }

  /** @throws PSQLException
    *   always: SSPI is not supported on Scala Native
    */
  @throws[SQLException]
  @throws[IOException]
  override def startSSPI(): Unit = {
    throw new PSQLException(
      GT.tr("SSPI authentication is not supported on Scala Native."),
      PSQLState.NOT_IMPLEMENTED
    )
  }

  /** @throws PSQLException
    *   always: SSPI is not supported on Scala Native
    */
  @throws[SQLException]
  @throws[IOException]
  override def continueSSPI(msgLength: Int): Unit = {
    throw new PSQLException(
      GT.tr("SSPI authentication is not supported on Scala Native."),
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
