/*
 * Copyright (c) 2015, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import org.postgresql.util.CanEstimateSize

/** Stores information on the parsed JDBC query. Used to cut parsing overhead
  * when executing the same query through Connection.prepareStatement(String).
  */
class CachedQuery(val key: AnyRef, val query: Query, val isFunction: Boolean)
    extends CanEstimateSize {

  private var executeCount: Int = 0

  def increaseExecuteCount(): Unit =
    if (executeCount < Int.MaxValue) executeCount += 1

  def increaseExecuteCount(inc: Int): Unit = {
    val newValue = executeCount + inc
    if (newValue > 0) executeCount = newValue
  }

  def getExecuteCount(): Int = executeCount

  override def getSize(): Long = {
    val queryLength = key match {
      case s: String          => s.length.toLong * 2L
      case c: CanEstimateSize => c.getSize()
      case _                  => 0L
    }
    queryLength * 2 + 100L
  }

  override def toString(): String =
    s"CachedQuery{executeCount=$executeCount, query=$query, isFunction=$isFunction}"
}
