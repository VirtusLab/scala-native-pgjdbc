/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql

import java.sql.SQLException

trait PGStatement {
  @throws[SQLException]
  def getLastOID(): Long

  @deprecated("As of build 302, replaced by setPrepareThreshold(int)", "7.3")
  @throws[SQLException]
  def setUseServerPrepare(flag: Boolean): Unit

  def isUseServerPrepare(): Boolean

  @throws[SQLException]
  def setPrepareThreshold(threshold: Int): Unit

  def getPrepareThreshold(): Int

  def setAdaptiveFetch(adaptiveFetch: Boolean): Unit

  def getAdaptiveFetch(): Boolean
}

object PGStatement {
  final val DATE_POSITIVE_INFINITY = 9223372036825200000L
  final val DATE_NEGATIVE_INFINITY = -9223372036832400000L
  final val DATE_POSITIVE_SMALLER_INFINITY = 185543533774800000L
  final val DATE_NEGATIVE_SMALLER_INFINITY = -185543533774800000L
}
