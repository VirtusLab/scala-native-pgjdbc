/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql

import org.postgresql.copy.CopyManager
import org.postgresql.jdbc.PreferQueryMode
import org.postgresql.largeobject.LargeObjectManager

import java.sql.SQLException

// TODO: stub - full implementation in Wave 5.3
// Only the methods needed by TestUtil are defined here.
trait PGConnection {
  def getBackendPID(): Int
  def getPreferQueryMode(): PreferQueryMode
  @throws[SQLException]
  def getCopyAPI(): CopyManager
  @throws[SQLException]
  def getLargeObjectAPI(): LargeObjectManager
}
