/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

package org.postgresql.sspi

import java.io.IOException
import java.sql.SQLException

/** Use Waffle-JNI to support SSPI authentication when PgJDBC is running on a
  * Windows client and talking to a Windows server.
  *
  * SSPI is not supported on a non-Windows client.
  *
  * In the Scala Native reimplementation, libpq handles SSPI authentication
  * natively.
  */
trait ISSPIClient {
  def isSSPISupported(): Boolean

  @throws[SQLException]
  @throws[IOException]
  def startSSPI(): Unit

  @throws[SQLException]
  @throws[IOException]
  def continueSSPI(msgLength: Int): Unit

  def dispose(): Unit
}
