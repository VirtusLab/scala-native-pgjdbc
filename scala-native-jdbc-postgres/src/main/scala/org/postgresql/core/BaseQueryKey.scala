/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.util.CanEstimateSize

/** This class is used as a cache key for simple statements that have no
  * "returning columns". Prepared statements that have no returning columns use
  * just `String sql` as a key. Simple and Prepared statements that have
  * returning columns use [[QueryWithReturningColumnsKey]] as a cache key.
  */
private[core] class BaseQueryKey private[core] (
    val sql: String,
    val isParameterized: Boolean,
    val escapeProcessing: Boolean
) extends CanEstimateSize {

  override def toString(): String =
    "BaseQueryKey{" +
      "sql='" + sql + '\'' +
      ", isParameterized=" + isParameterized +
      ", escapeProcessing=" + escapeProcessing +
      '}'

  override def getSize(): Long = {
    if (sql == null) { // just in case
      16
    } else {
      16 + sql.length() * 2L // 2 bytes per char, revise with Java 9's compact strings
    }
  }

  override def equals(o: Any): Boolean = {
    if (this eq o.asInstanceOf[AnyRef]) {
      true
    } else if (o == null || getClass() != o.getClass()) {
      false
    } else {
      val that = o.asInstanceOf[BaseQueryKey]

      if (isParameterized != that.isParameterized) {
        false
      } else if (escapeProcessing != that.escapeProcessing) {
        false
      } else {
        if (sql != null) sql.equals(that.sql) else that.sql == null
      }
    }
  }

  override def hashCode(): Int = {
    var result = if (sql != null) sql.hashCode() else 0
    result = 31 * result + (if (isParameterized) 1 else 0)
    result = 31 * result + (if (escapeProcessing) 1 else 0)
    result
  }
}
