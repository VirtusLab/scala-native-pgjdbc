/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3.adaptivefetch

import org.postgresql.PGProperty
import org.postgresql.core.Query

import java.sql.SQLException
import java.util.{HashMap, Properties}

/** The main purpose of this class is to handle adaptive fetching process. Adaptive fetching is used
  * to compute fetch size to fully use size defined by maxResultBuffer. Computing is made by dividing
  * maxResultBuffer size by max row result size noticed so far. Each query have separate adaptive
  * fetch size computed, but same queries have it shared. If adaptive fetch is turned on, first fetch
  * is going to be made with defaultRowFetchSize, next fetching of resultSet will be made with
  * computed adaptive fetch size. If adaptive fetch is turned on during fetching, then first fetching
  * made by ResultSet will be made with defaultRowFetchSize, next will use computed adaptive fetch
  * size. Property adaptiveFetch need properties defaultRowFetchSize and maxResultBuffer to work.
  */
class AdaptiveFetchCache @throws[SQLException] (maximumResultBufferSize0: Long, info: Properties) {

  // Scala Native: the fields below are private[adaptivefetch] instead of private (and
  // minimumAdaptiveFetchSize a var instead of final), so that AdaptiveFetchCacheTests can read and
  // write them without reflection (pgjdbc's AdaptiveFetchCacheTest uses getDeclaredField/set).
  private[adaptivefetch] val adaptiveFetchInfoMap =
    new HashMap[String, AdaptiveFetchCacheEntry]()
  private[adaptivefetch] var adaptiveFetch: Boolean =
    PGProperty.ADAPTIVE_FETCH.getBoolean(info)
  private[adaptivefetch] var minimumAdaptiveFetchSize: Int =
    PGProperty.ADAPTIVE_FETCH_MINIMUM.getInt(info)
  private[adaptivefetch] var maximumAdaptiveFetchSize: Int =
    PGProperty.ADAPTIVE_FETCH_MAXIMUM.getInt(info)
  private[adaptivefetch] var maximumResultBufferSize: Long = maximumResultBufferSize0

  /** Add query to being cached and computing adaptive fetch size.
    *
    * @param adaptiveFetch
    *   state of adaptive fetch, which should be used during adding query
    * @param query
    *   query to be cached
    */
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

  /** Update adaptive fetch size for given query.
    *
    * @param adaptiveFetch
    *   state of adaptive fetch, which should be used during updating fetch size for query
    * @param query
    *   query to be updated
    * @param maximumRowSizeBytes
    *   max row size used during updating information about adaptive fetch size for given query
    */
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

  /** Get adaptive fetch size for given query.
    *
    * @param adaptiveFetch
    *   state of adaptive fetch, which should be used during getting fetch size for query
    * @param query
    *   query to which we want get adaptive fetch size
    * @return
    *   adaptive fetch size for query or -1 if size doesn't exist/adaptive fetch state is false
    */
  def getFetchSizeForQuery(adaptiveFetch: Boolean, query: Query): Int = {
    if (adaptiveFetch && maximumResultBufferSize != -1) {
      val sql = query.getNativeSql().trim()
      val entry = adaptiveFetchInfoMap.get(sql)
      if (entry != null) return entry.getSize()
    }
    -1
  }

  /** Remove query information from caching.
    *
    * @param adaptiveFetch
    *   state of adaptive fetch, which should be used during removing fetch size for query
    * @param query
    *   query to be removed from caching
    */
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

  /** Set maximum and minimum constraints on given value.
    *
    * @param actualSize
    *   value which should be the computed fetch size
    * @return
    *   value which meet the constraints
    */
  private def adjustFetchSize(actualSize: Int): Int = {
    val s = adjustMaximumFetchSize(actualSize)
    adjustMinimumFetchSize(s)
  }

  /** Set minimum constraint on given value.
    *
    * @param actualSize
    *   value which should be the computed fetch size
    * @return
    *   value which meet the minimum constraint
    */
  private def adjustMinimumFetchSize(actualSize: Int): Int = {
    if (minimumAdaptiveFetchSize == 0) actualSize
    else if (minimumAdaptiveFetchSize > actualSize) minimumAdaptiveFetchSize
    else actualSize
  }

  /** Set maximum constraint on given value.
    *
    * @param actualSize
    *   value which should be the computed fetch size
    * @return
    *   value which meet the maximum constraint
    */
  private def adjustMaximumFetchSize(actualSize: Int): Int = {
    if (maximumAdaptiveFetchSize == -1) actualSize
    else if (maximumAdaptiveFetchSize < actualSize) maximumAdaptiveFetchSize
    else actualSize
  }

  /** Get state of adaptive fetch.
    *
    * @return
    *   state of adaptive fetch
    */
  def getAdaptiveFetch(): Boolean = adaptiveFetch

  /** Set state of adaptive fetch.
    *
    * @param adaptiveFetch
    *   desired state of adaptive fetch
    */
  def setAdaptiveFetch(adaptiveFetch: Boolean): Unit =
    this.adaptiveFetch = adaptiveFetch
}
