/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import org.postgresql.util.CanEstimateSize

class BaseQueryKey(
    val sql: String,
    val isParameterized: Boolean,
    val escapeProcessing: Boolean
) extends CanEstimateSize {

  override def toString: String =
    s"BaseQueryKey{sql='$sql', isParameterized=$isParameterized, escapeProcessing=$escapeProcessing}"

  override def getSize(): Long = {
    if (sql == null) 16L
    else 16L + sql.length() * 2L
  }

  override def equals(o: Any): Boolean = {
    if (this eq o.asInstanceOf[AnyRef]) return true
    o match {
      case that: BaseQueryKey if this.getClass == that.getClass =>
        isParameterized == that.isParameterized &&
        escapeProcessing == that.escapeProcessing &&
        (if (sql != null) sql == that.sql else that.sql == null)
      case _ => false
    }
  }

  override def hashCode(): Int = {
    var result = if (sql != null) sql.hashCode() else 0
    result = 31 * result + (if (isParameterized) 1 else 0)
    result = 31 * result + (if (escapeProcessing) 1 else 0)
    result
  }
}
