/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import java.util.Arrays as JArrays

class QueryWithReturningColumnsKey(
    sql: String,
    isParameterized: Boolean,
    escapeProcessing: Boolean,
    _columnNames: Array[String] | Null
) extends BaseQueryKey(sql, isParameterized, escapeProcessing) {

  val columnNames: Array[String] =
    if (_columnNames == null) Array("*") else _columnNames

  private var _size: Int = 0

  override def getSize(): Long = {
    var size = this._size
    if (size != 0) return size.toLong
    size = super.getSize().toInt
    if (columnNames != null) {
      size += 16
      for (columnName <- columnNames) {
        size += columnName.length() * 2
      }
    }
    this._size = size
    size.toLong
  }

  override def toString: String =
    s"QueryWithReturningColumnsKey{sql='$sql', isParameterized=$isParameterized, escapeProcessing=$escapeProcessing, columnNames=${JArrays.toString(columnNames.asInstanceOf[Array[AnyRef]])}}"

  override def equals(o: Any): Boolean = {
    if (this eq o.asInstanceOf[AnyRef]) return true
    o match {
      case that: QueryWithReturningColumnsKey
          if this.getClass == that.getClass =>
        if (!super.equals(o)) return false
        JArrays.equals(
          columnNames.asInstanceOf[Array[AnyRef]],
          that.columnNames.asInstanceOf[Array[AnyRef]]
        )
      case _ => false
    }
  }

  override def hashCode(): Int = {
    var result = super.hashCode()
    result =
      31 * result + JArrays.hashCode(columnNames.asInstanceOf[Array[AnyRef]])
    result
  }
}
