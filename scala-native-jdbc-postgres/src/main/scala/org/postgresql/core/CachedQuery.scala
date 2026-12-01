/*
 * Copyright (c) 2015, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.util.CanEstimateSize

/** Stores information on the parsed JDBC query. It is used to cut parsing
  * overhead when executing the same query through
  * [[java.sql.Connection#prepareStatement(String)]].
  *
  * @param key
  *   Cache key. [[String]] or `org.postgresql.util.CanEstimateSize`.
  */
class CachedQuery(
    /** Cache key. [[String]] or `org.postgresql.util.CanEstimateSize`. */
    val key: AnyRef,
    val query: Query,
    val isFunction: Boolean
) extends CanEstimateSize {
  // Java: assert key instanceof String || key instanceof CanEstimateSize : "CachedQuery.key should
  // either be String or implement CanEstimateSize. Actual class is " + key.getClass();
  // Java assertions are disabled by default (no -ea); Scala's assert is always on, so it is omitted.

  private var executeCount: Int = 0

  def increaseExecuteCount(): Unit = {
    if (executeCount < Integer.MAX_VALUE) {
      executeCount += 1
    }
  }

  def increaseExecuteCount(inc: Int): Unit = {
    val newValue = executeCount + inc
    if (newValue > 0) { // if overflows, just ignore the update
      executeCount = newValue
    }
  }

  /** Number of times this statement has been used.
    *
    * @return
    *   number of times this statement has been used
    */
  def getExecuteCount(): Int = executeCount

  override def getSize(): Long = {
    val queryLength: Long =
      if (key.isInstanceOf[String]) {
        key.asInstanceOf[String].length() * 2L // 2 bytes per char, revise with Java 9's compact strings
      } else {
        key.asInstanceOf[CanEstimateSize].getSize()
      }
    queryLength * 2 /* original query and native sql */ +
      100L /* entry in hash map, CachedQuery wrapper, etc */
  }

  override def toString(): String =
    "CachedQuery{" +
      "executeCount=" + executeCount +
      ", query=" + query +
      ", isFunction=" + isFunction +
      '}'
}
