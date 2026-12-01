/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package org.postgresql.core.v3.adaptivefetch

/** The private state of an AdaptiveFetchCache that pgjdbc's AdaptiveFetchCacheTest reads and writes
  * through reflection. The JVM version (`.jvm/src/test/scala`) keeps pgjdbc's reflection.
  *
  * Scala Native version: there is no `Class.getDeclaredField` (a reachable call to it does not link),
  * so the fields are accessed directly from this package: the driver declares them
  * `private[adaptivefetch]` (and `minimumAdaptiveFetchSize` a `var`, since pgjdbc's test overwrites
  * the final field through reflection).
  */
object AdaptiveFetchCacheTestAccess:

  def getInfoMapVariable(adaptiveFetchCache: AdaptiveFetchCache): java.util.Map[String, AdaptiveFetchCacheEntry] =
    adaptiveFetchCache.adaptiveFetchInfoMap

  def getMinimumSizeVariable(adaptiveFetchCache: AdaptiveFetchCache): Int =
    adaptiveFetchCache.minimumAdaptiveFetchSize

  def getMaximumSizeVariable(adaptiveFetchCache: AdaptiveFetchCache): Int =
    adaptiveFetchCache.maximumAdaptiveFetchSize

  def getAdaptiveFetchVariable(adaptiveFetchCache: AdaptiveFetchCache): Boolean =
    adaptiveFetchCache.adaptiveFetch

  def getMaximumBufferVariable(adaptiveFetchCache: AdaptiveFetchCache): Long =
    adaptiveFetchCache.maximumResultBufferSize

  def setMinimumSizeVariable(adaptiveFetchCache: AdaptiveFetchCache, value: Int): Unit =
    adaptiveFetchCache.minimumAdaptiveFetchSize = value

  def setMaximumSizeVariable(adaptiveFetchCache: AdaptiveFetchCache, value: Int): Unit =
    adaptiveFetchCache.maximumAdaptiveFetchSize = value

  def setAdaptiveFetchVariable(adaptiveFetchCache: AdaptiveFetchCache, value: Boolean): Unit =
    adaptiveFetchCache.adaptiveFetch = value

  def setMaximumBufferVariable(adaptiveFetchCache: AdaptiveFetchCache, value: Long): Unit =
    adaptiveFetchCache.maximumResultBufferSize = value
