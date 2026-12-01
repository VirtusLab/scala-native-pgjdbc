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

import java.io.IOException
import java.sql.SQLException

import scala.scalanative.reflect.annotation.EnableReflectiveInstantiation

/** Use Waffle-JNI to support SSPI authentication when PgJDBC is running on a
  * Windows client and talking to a Windows server.
  *
  * SSPI is not supported on a non-Windows client.
  *
  * In the Scala Native reimplementation, libpq handles SSPI authentication
  * natively.
  */
// Scala Native: ConnectionFactoryImpl.createSSPI looks SSPIClient up by name, as pgjdbc does with
// Class.forName + getDeclaredConstructor; that needs reflective instantiation enabled.
@EnableReflectiveInstantiation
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
