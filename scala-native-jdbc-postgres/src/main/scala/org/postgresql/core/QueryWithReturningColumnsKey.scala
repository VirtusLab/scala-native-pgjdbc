/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import java.util.Arrays

/** Cache key for a query that have some returning columns.
  * {@code columnNames} should contain non-quoted column names.
  * The parser will quote them automatically.
  *
  * <p>There's a special case of {@code columnNames == new String[]{"*"}} that means all columns
  * should be returned. {@link Parser} is aware of that and does not quote {@code *}</p>
  */
private[core] class QueryWithReturningColumnsKey private[core] (
    sql: String,
    isParameterized: Boolean,
    escapeProcessing: Boolean,
    columnNames0: Array[String] | Null
) extends BaseQueryKey(sql, isParameterized, escapeProcessing) {
  val columnNames: Array[String] = {
    var columnNames = columnNames0
    if (columnNames == null) {
      // TODO: teach parser to fetch key columns somehow when no column names were given
      columnNames = Array[String]("*")
    }
    columnNames.asInstanceOf[Array[String]]
  }
  private var size: Int = 0 // query length cannot exceed MAX_INT

  override def getSize(): Long = {
    var size = this.size
    if (size != 0) {
      return size.toLong
    }
    size = super.getSize().toInt
    if (columnNames != null) {
      size += 16 // array itself
      for (columnName <- columnNames) {
        size += columnName.length() * 2 // 2 bytes per char, revise with Java 9's compact strings
      }
    }
    this.size = size
    size.toLong
  }

  override def toString(): String = {
    "QueryWithReturningColumnsKey{" +
      "sql='" + sql + '\'' +
      ", isParameterized=" + isParameterized +
      ", escapeProcessing=" + escapeProcessing +
      ", columnNames=" + Arrays.toString(columnNames.asInstanceOf[Array[AnyRef]]) +
      '}'
  }

  override def equals(o: Any): Boolean = {
    if (this eq o.asInstanceOf[AnyRef]) {
      return true
    }
    if (o == null || (getClass() ne o.asInstanceOf[AnyRef].getClass())) {
      return false
    }
    if (!super.equals(o)) {
      return false
    }

    val that = o.asInstanceOf[QueryWithReturningColumnsKey]

    // Probably incorrect - comparing Object[] arrays with Arrays.equals
    Arrays.equals(columnNames.asInstanceOf[Array[AnyRef]], that.columnNames.asInstanceOf[Array[AnyRef]])
  }

  override def hashCode(): Int = {
    var result = super.hashCode()
    result = 31 * result + Arrays.hashCode(columnNames.asInstanceOf[Array[AnyRef]])
    result
  }
}
