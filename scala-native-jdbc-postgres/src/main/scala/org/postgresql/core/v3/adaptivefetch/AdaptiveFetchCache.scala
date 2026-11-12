/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core.v3.adaptivefetch

import org.postgresql.PGProperty
import org.postgresql.core.Query

import java.sql.SQLException
import java.util.{HashMap, Properties}

class AdaptiveFetchCache(maximumResultBufferSize: Long, info: Properties) {

  private val adaptiveFetchInfoMap =
    new HashMap[String, AdaptiveFetchCacheEntry]()
  private var adaptiveFetch: Boolean =
    PGProperty.ADAPTIVE_FETCH.getBoolean(info)
  private val minimumAdaptiveFetchSize: Int =
    PGProperty.ADAPTIVE_FETCH_MINIMUM.getInt(info)
  private var maximumAdaptiveFetchSize: Int =
    PGProperty.ADAPTIVE_FETCH_MAXIMUM.getInt(info)

  def addNewQuery(adaptiveFetch: Boolean, query: Query): Unit = {
    if (adaptiveFetch && maximumResultBufferSize != -1) {
      val sql = query.getNativeSql().trim()
      var entry = adaptiveFetchInfoMap.get(sql)
      if (entry == null) {
        entry = new AdaptiveFetchCacheEntry()
      }
      entry.incrementCounter()
      adaptiveFetchInfoMap.put(sql, entry)
    }
  }

  def updateQueryFetchSize(
      adaptiveFetch: Boolean,
      query: Query,
      maximumRowSizeBytes: Int
  ): Unit = {
    if (adaptiveFetch && maximumResultBufferSize != -1) {
      val sql = query.getNativeSql().trim()
      val entry = adaptiveFetchInfoMap.get(sql)
      if (entry != null) {
        val adaptiveMaximumRowSize = entry.getMaximumRowSizeBytes()
        if (
          adaptiveMaximumRowSize < maximumRowSizeBytes && maximumRowSizeBytes > 0
        ) {
          var newFetchSize =
            (maximumResultBufferSize / maximumRowSizeBytes).toInt
          newFetchSize = adjustFetchSize(newFetchSize)
          entry.setMaximumRowSizeBytes(maximumRowSizeBytes)
          entry.setSize(newFetchSize)
          adaptiveFetchInfoMap.put(sql, entry)
        }
      }
    }
  }

  def getFetchSizeForQuery(adaptiveFetch: Boolean, query: Query): Int = {
    if (adaptiveFetch && maximumResultBufferSize != -1) {
      val sql = query.getNativeSql().trim()
      val entry = adaptiveFetchInfoMap.get(sql)
      if (entry != null) return entry.getSize()
    }
    -1
  }

  def removeQuery(adaptiveFetch: Boolean, query: Query): Unit = {
    if (adaptiveFetch && maximumResultBufferSize != -1) {
      val sql = query.getNativeSql().trim()
      val entry = adaptiveFetchInfoMap.get(sql)
      if (entry != null) {
        entry.decrementCounter()
        if (entry.getCounter() < 1) {
          adaptiveFetchInfoMap.remove(sql)
        } else {
          adaptiveFetchInfoMap.put(sql, entry)
        }
      }
    }
  }

  private def adjustFetchSize(actualSize: Int): Int = {
    val s = adjustMaximumFetchSize(actualSize)
    adjustMinimumFetchSize(s)
  }

  private def adjustMinimumFetchSize(actualSize: Int): Int = {
    if (minimumAdaptiveFetchSize == 0) actualSize
    else if (minimumAdaptiveFetchSize > actualSize) minimumAdaptiveFetchSize
    else actualSize
  }

  private def adjustMaximumFetchSize(actualSize: Int): Int = {
    if (maximumAdaptiveFetchSize == -1) actualSize
    else if (maximumAdaptiveFetchSize < actualSize) maximumAdaptiveFetchSize
    else actualSize
  }

  def getAdaptiveFetch(): Boolean = adaptiveFetch

  def setAdaptiveFetch(adaptiveFetch: Boolean): Unit =
    this.adaptiveFetch = adaptiveFetch
}
