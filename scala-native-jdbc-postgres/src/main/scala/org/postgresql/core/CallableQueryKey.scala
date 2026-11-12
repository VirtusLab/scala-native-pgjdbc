/*
 * Copyright (c) 2015, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

class CallableQueryKey(sql: String) extends BaseQueryKey(sql, true, true) {

  override def toString: String =
    s"CallableQueryKey{sql='${this.sql}', isParameterized=${this.isParameterized}, escapeProcessing=${this.escapeProcessing}}"

  override def hashCode(): Int = super.hashCode() * 31

  override def equals(o: Any): Boolean = super.equals(o)
}
