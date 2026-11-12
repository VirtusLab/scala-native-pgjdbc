/*
 * Copyright (c) 2015, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

class JdbcCallParseInfo(
    private val sql: String,
    private val _isFunction: Boolean
) {
  def getSql(): String = sql
  def isFunction(): Boolean = _isFunction
}
