/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package org.postgresql.core.v3.adaptivefetch

import java.lang.reflect.Field

/** The private state of an AdaptiveFetchCache that pgjdbc's AdaptiveFetchCacheTest reads and writes
  * through reflection ("Here are methods for retrieving values from adaptiveFetchCache without
  * calling methods").
  *
  * JVM version: the tests run against real pgjdbc, so this is pgjdbc's own reflection code, unchanged.
  * The Scala Native version (`.native/src/test/scala`) cannot use reflection: Scala Native has no
  * `Class.getDeclaredField` (a reachable call to it does not link).
  */
object AdaptiveFetchCacheTestAccess:

  // Strings containing variables names in AdaptiveFetchCache class
  private val infoMapVariableName = "adaptiveFetchInfoMap"
  private val minimumSizeVariableName = "minimumAdaptiveFetchSize"
  private val maximumSizeVariableName = "maximumAdaptiveFetchSize"
  private val adaptiveFetchVariableName = "adaptiveFetch"
  private val maximumBufferSizeVariableName = "maximumResultBufferSize"

  private def field(adaptiveFetchCache: AdaptiveFetchCache, name: String): Field =
    val field = adaptiveFetchCache.getClass().getDeclaredField(name)
    field.setAccessible(true)
    field

  def getInfoMapVariable(adaptiveFetchCache: AdaptiveFetchCache): java.util.Map[String, AdaptiveFetchCacheEntry] =
    field(adaptiveFetchCache, infoMapVariableName)
      .get(adaptiveFetchCache)
      .asInstanceOf[java.util.Map[String, AdaptiveFetchCacheEntry]]

  def getMinimumSizeVariable(adaptiveFetchCache: AdaptiveFetchCache): Int =
    field(adaptiveFetchCache, minimumSizeVariableName).get(adaptiveFetchCache).asInstanceOf[Integer]

  def getMaximumSizeVariable(adaptiveFetchCache: AdaptiveFetchCache): Int =
    field(adaptiveFetchCache, maximumSizeVariableName).get(adaptiveFetchCache).asInstanceOf[Integer]

  def getAdaptiveFetchVariable(adaptiveFetchCache: AdaptiveFetchCache): Boolean =
    field(adaptiveFetchCache, adaptiveFetchVariableName).get(adaptiveFetchCache).asInstanceOf[java.lang.Boolean]

  def getMaximumBufferVariable(adaptiveFetchCache: AdaptiveFetchCache): Long =
    field(adaptiveFetchCache, maximumBufferSizeVariableName).get(adaptiveFetchCache).asInstanceOf[java.lang.Long]

  def setMinimumSizeVariable(adaptiveFetchCache: AdaptiveFetchCache, value: Int): Unit =
    field(adaptiveFetchCache, minimumSizeVariableName).set(adaptiveFetchCache, Integer.valueOf(value))

  def setMaximumSizeVariable(adaptiveFetchCache: AdaptiveFetchCache, value: Int): Unit =
    field(adaptiveFetchCache, maximumSizeVariableName).set(adaptiveFetchCache, Integer.valueOf(value))

  def setAdaptiveFetchVariable(adaptiveFetchCache: AdaptiveFetchCache, value: Boolean): Unit =
    field(adaptiveFetchCache, adaptiveFetchVariableName).set(adaptiveFetchCache, java.lang.Boolean.valueOf(value))

  def setMaximumBufferVariable(adaptiveFetchCache: AdaptiveFetchCache, value: Long): Unit =
    field(adaptiveFetchCache, maximumBufferSizeVariableName).set(adaptiveFetchCache, java.lang.Long.valueOf(value))
