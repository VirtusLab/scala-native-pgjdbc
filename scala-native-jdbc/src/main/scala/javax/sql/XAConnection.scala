/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.sql

import java.sql.SQLException
import javax.transaction.xa.XAResource

trait XAConnection extends PooledConnection {
  @throws[SQLException]
  def getXAResource(): XAResource
}
