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
import org.postgresql.core.{ParameterList, Query, SqlCommand}
import org.postgresql.core.v3.SqlSerializationContext

import java.util.{Map as JMap, Properties}

/**
 * Ported from pgjdbc's core/v3/adaptivefetch/AdaptiveFetchCacheTest.java.
 * Unit tests for AdaptiveFetchCache class.
 *
 * pgjdbc reads and writes the cache's private fields through reflection (getInfoMapVariable,
 * setMinimumSizeVariable, ...). Scala Native: there is no reflection, so those helpers delegate to
 * the platform-specific AdaptiveFetchCacheTestAccess (pgjdbc's reflection code on the JVM).
 */
class AdaptiveFetchCacheTests extends munit.FunSuite:

  private val size: Int = 1000

  /**
   * Simple setup to create new AdaptiveFetchCache with buffer size 1000.
   */
  private val cache = FunFixture[AdaptiveFetchCache](
    setup = _ =>
      val properties = new Properties()
      new AdaptiveFetchCache(size, properties),
    teardown = _ => ()
  )

  // Here are methods for retrieving values from adaptiveFetchCache without calling methods
  // Scala Native: pgjdbc uses reflection here; see AdaptiveFetchCacheTestAccess.

  private def getInfoMapVariable(c: AdaptiveFetchCache): JMap[String, AdaptiveFetchCacheEntry] =
    AdaptiveFetchCacheTestAccess.getInfoMapVariable(c)

  private def getMinimumSizeVariable(c: AdaptiveFetchCache): Int =
    AdaptiveFetchCacheTestAccess.getMinimumSizeVariable(c)

  private def getMaximumSizeVariable(c: AdaptiveFetchCache): Int =
    AdaptiveFetchCacheTestAccess.getMaximumSizeVariable(c)

  private def getAdaptiveFetchVariable(c: AdaptiveFetchCache): Boolean =
    AdaptiveFetchCacheTestAccess.getAdaptiveFetchVariable(c)

  private def getMaximumBufferVariable(c: AdaptiveFetchCache): Long =
    AdaptiveFetchCacheTestAccess.getMaximumBufferVariable(c)

  private def setMinimumSizeVariable(c: AdaptiveFetchCache, value: Int): Unit =
    AdaptiveFetchCacheTestAccess.setMinimumSizeVariable(c, value)

  private def setMaximumSizeVariable(c: AdaptiveFetchCache, value: Int): Unit =
    AdaptiveFetchCacheTestAccess.setMaximumSizeVariable(c, value)

  private def setAdaptiveFetchVariable(c: AdaptiveFetchCache, value: Boolean): Unit =
    AdaptiveFetchCacheTestAccess.setAdaptiveFetchVariable(c, value)

  // Unused in pgjdbc's test as well; kept for completeness.
  private def setMaximumBufferVariable(c: AdaptiveFetchCache, value: Long): Unit =
    AdaptiveFetchCacheTestAccess.setMaximumBufferVariable(c, value)

  /**
   * Tests for calling constructor with empty properties (just asserts after setUp).
   */
  cache.test("constructorDefault") { adaptiveFetchCache =>
    assert(getInfoMapVariable(adaptiveFetchCache) != null)
    assertEquals(getMaximumBufferVariable(adaptiveFetchCache), size.toLong)
    assert(!getAdaptiveFetchVariable(adaptiveFetchCache))
    assertEquals(getMinimumSizeVariable(adaptiveFetchCache), 0)
    assertEquals(getMaximumSizeVariable(adaptiveFetchCache), -1)
  }

  /**
   * Test for calling constructor with information about adaptiveFetch property.
   */
  test("constructorWithAdaptiveFetch") {
    val properties = new Properties()
    val expectedValue = true
    PGProperty.ADAPTIVE_FETCH.set(properties, expectedValue)

    val adaptiveFetchCache = new AdaptiveFetchCache(size, properties)

    assert(getInfoMapVariable(adaptiveFetchCache) != null)
    assertEquals(getMaximumBufferVariable(adaptiveFetchCache), size.toLong)
    assertEquals(getAdaptiveFetchVariable(adaptiveFetchCache), expectedValue)
    assertEquals(getMinimumSizeVariable(adaptiveFetchCache), 0)
    assertEquals(getMaximumSizeVariable(adaptiveFetchCache), -1)
  }

  /**
   * Test for calling constructor with information about adaptiveFetchMinimum property.
   */
  test("constructorWithMinimumSize") {
    val properties = new Properties()
    val expectedValue = 100
    PGProperty.ADAPTIVE_FETCH_MINIMUM.set(properties, expectedValue)

    val adaptiveFetchCache = new AdaptiveFetchCache(size, properties)

    assert(getInfoMapVariable(adaptiveFetchCache) != null)
    assertEquals(getMaximumBufferVariable(adaptiveFetchCache), size.toLong)
    assert(!getAdaptiveFetchVariable(adaptiveFetchCache))
    assertEquals(getMinimumSizeVariable(adaptiveFetchCache), expectedValue)
    assertEquals(getMaximumSizeVariable(adaptiveFetchCache), -1)
  }

  /**
   * Test for calling constructor with information about adaptiveFetchMaximum property.
   */
  test("constructorWithMaximumSize") {
    val properties = new Properties()
    val expectedValue = 100
    PGProperty.ADAPTIVE_FETCH_MAXIMUM.set(properties, expectedValue)

    val adaptiveFetchCache = new AdaptiveFetchCache(size, properties)

    assert(getInfoMapVariable(adaptiveFetchCache) != null)
    assertEquals(getMaximumBufferVariable(adaptiveFetchCache), size.toLong)
    assert(!getAdaptiveFetchVariable(adaptiveFetchCache))
    assertEquals(getMinimumSizeVariable(adaptiveFetchCache), 0)
    assertEquals(getMaximumSizeVariable(adaptiveFetchCache), expectedValue)
  }

  /**
   * Test for calling constructor with information about adaptiveFetch, adaptiveFetchMinimum and
   * adaptiveFetchMaximum properties.
   */
  test("constructorWithAllProperties") {
    val properties = new Properties()
    val expectedAdaptiveFetchValue = false
    val expectedMinimumSizeValue = 70
    val expectedMaximumSizeValue = 130
    PGProperty.ADAPTIVE_FETCH.set(properties, expectedAdaptiveFetchValue)
    PGProperty.ADAPTIVE_FETCH_MINIMUM.set(properties, expectedMinimumSizeValue)
    PGProperty.ADAPTIVE_FETCH_MAXIMUM.set(properties, expectedMaximumSizeValue)

    val adaptiveFetchCache = new AdaptiveFetchCache(size, properties)

    assert(getInfoMapVariable(adaptiveFetchCache) != null)
    assertEquals(getMaximumBufferVariable(adaptiveFetchCache), size.toLong)
    assertEquals(getAdaptiveFetchVariable(adaptiveFetchCache), expectedAdaptiveFetchValue)
    assertEquals(getMinimumSizeVariable(adaptiveFetchCache), expectedMinimumSizeValue)
    assertEquals(getMaximumSizeVariable(adaptiveFetchCache), expectedMaximumSizeValue)
  }

  /**
   * Test for calling addNewQuery method.
   */
  cache.test("addingSingleQuery") { adaptiveFetchCache =>
    val expectedQuery = "test-query"
    val adaptiveFetch = true

    adaptiveFetchCache.addNewQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    val map = getInfoMapVariable(adaptiveFetchCache)

    assertEquals(map.size(), 1)
    assert(map.get(expectedQuery) != null)
  }

  /**
   * Test for calling addNewQuery method, but adaptiveFetch is set to false.
   */
  cache.test("addingSingleQueryWithoutAdaptiveFetch") { adaptiveFetchCache =>
    val expectedQuery = "test-query"
    val adaptiveFetch = false

    adaptiveFetchCache.addNewQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    val map = getInfoMapVariable(adaptiveFetchCache)

    assertEquals(map.size(), 0)
    assert(map.get(expectedQuery) == null)
  }

  /**
   * Test for calling addNewQuery method twice with the same query. The query should be added only
   * once, with counter set as 2.
   */
  cache.test("addingSameQueryTwoTimes") { adaptiveFetchCache =>
    val expectedQuery = "test-query"
    val adaptiveFetch = true

    adaptiveFetchCache.addNewQuery(adaptiveFetch, new MockUpQuery(expectedQuery))
    adaptiveFetchCache.addNewQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    val map = getInfoMapVariable(adaptiveFetchCache)

    assertEquals(map.size(), 1)
    assert(map.get(expectedQuery) != null)
    assertEquals(map.get(expectedQuery).getCounter(), 2)
  }

  /**
   * Test for calling addNewQuery method twice with the same query, but with adaptiveFetch is set to
   * false. The query shouldn't be added.
   */
  cache.test("addingSameQueryTwoTimesWithoutAdaptiveFetch") { adaptiveFetchCache =>
    val expectedQuery = "test-query"
    val adaptiveFetch = false

    adaptiveFetchCache.addNewQuery(adaptiveFetch, new MockUpQuery(expectedQuery))
    adaptiveFetchCache.addNewQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    val map = getInfoMapVariable(adaptiveFetchCache)

    assertEquals(map.size(), 0)
    assert(map.get(expectedQuery) == null)
  }

  /**
   * Test for calling addNewQuery method twice with different queries. Both queries should be
   * added.
   */
  cache.test("addingTwoDifferentQueries") { adaptiveFetchCache =>
    val expectedQuery = "test-query-1"
    val expectedQuery2 = "test-query-2"
    val adaptiveFetch = true

    adaptiveFetchCache.addNewQuery(adaptiveFetch, new MockUpQuery(expectedQuery))
    adaptiveFetchCache.addNewQuery(adaptiveFetch, new MockUpQuery(expectedQuery2))

    val map = getInfoMapVariable(adaptiveFetchCache)

    assertEquals(map.size(), 2)
    assert(map.get(expectedQuery) != null)
    assertEquals(map.get(expectedQuery).getCounter(), 1)
    assert(map.get(expectedQuery2) != null)
    assertEquals(map.get(expectedQuery).getCounter(), 1)
  }

  /**
   * Test for calling addNewQuery method twice with different queries, but adaptiveFetch is set to
   * false. Both queries shouldn't be added.
   */
  cache.test("addingTwoDifferentQueriesWithoutAdaptiveFetch") { adaptiveFetchCache =>
    val expectedQuery = "test-query-1"
    val expectedQuery2 = "test-query-2"
    val adaptiveFetch = false

    adaptiveFetchCache.addNewQuery(adaptiveFetch, new MockUpQuery(expectedQuery))
    adaptiveFetchCache.addNewQuery(adaptiveFetch, new MockUpQuery(expectedQuery2))

    val map = getInfoMapVariable(adaptiveFetchCache)

    assertEquals(map.size(), 0)
    assert(map.get(expectedQuery) == null)
  }

  /**
   * Test for calling getAdaptiveFetch method with value true.
   */
  cache.test("gettingAdaptiveFetchIfTrue") { adaptiveFetchCache =>
    val expectedResult = true

    setAdaptiveFetchVariable(adaptiveFetchCache, expectedResult)

    assertEquals(adaptiveFetchCache.getAdaptiveFetch(), expectedResult)
  }

  /**
   * Test for calling getAdaptiveFetch method with value false.
   */
  cache.test("gettingAdaptiveFetchIfFalse") { adaptiveFetchCache =>
    val expectedResult = false

    setAdaptiveFetchVariable(adaptiveFetchCache, expectedResult)

    assertEquals(adaptiveFetchCache.getAdaptiveFetch(), expectedResult)
  }

  /**
   * Test for calling getFetchSizeForQuery method for not existing query. Should return value -1.
   */
  cache.test("gettingFetchSizeForNotExistingQuery") { adaptiveFetchCache =>
    val expectedQuery = "test-query"
    val adaptiveFetch = true

    val resultSize = adaptiveFetchCache
      .getFetchSizeForQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    assertEquals(resultSize, -1)
  }

  /**
   * Test for calling getFetchSizeForQuery method for not existing query, but adaptiveFetch is set
   * to false. Should return value -1.
   */
  cache.test("gettingFetchSizeForNotExistingQueryIfAdaptiveFetchFalse") { adaptiveFetchCache =>
    val expectedQuery = "test-query"
    val adaptiveFetch = false

    val resultSize = adaptiveFetchCache
      .getFetchSizeForQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    assertEquals(resultSize, -1)
  }

  /**
   * Test for calling getFetchSizeForQuery method for existing query. Should return set fetch size
   * for the query.
   */
  cache.test("gettingFetchSizeForExistingQuery") { adaptiveFetchCache =>
    val expectedQuery = "test-query"
    val adaptiveFetch = true

    val map = getInfoMapVariable(adaptiveFetchCache)

    val expectedSize = 500

    val adaptiveFetchCacheEntry = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry.setSize(expectedSize)
    map.put(expectedQuery, adaptiveFetchCacheEntry)

    val resultSize = adaptiveFetchCache
      .getFetchSizeForQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    assertEquals(resultSize, expectedSize)
  }

  /**
   * Test for calling getFetchSizeForQuery method for existing query, but adaptiveFetch is set to
   * false. Should return value -1.
   */
  cache.test("gettingFetchSizeForExistingQueryIfAdaptiveFetchFalse") { adaptiveFetchCache =>
    val expectedQuery = "test-query"
    val adaptiveFetch = false

    val map = getInfoMapVariable(adaptiveFetchCache)

    val newSize = 500

    val adaptiveFetchCacheEntry = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry.setSize(newSize)
    map.put(expectedQuery, adaptiveFetchCacheEntry)

    val resultSize = adaptiveFetchCache
      .getFetchSizeForQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    assertEquals(resultSize, -1)
  }

  /**
   * Test for calling removeQuery method for not existing query. Should nothing happen.
   */
  cache.test("removingNotExistingQuery") { adaptiveFetchCache =>
    val expectedQuery = "test-query"
    val adaptiveFetch = true

    adaptiveFetchCache.removeQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    val map = getInfoMapVariable(adaptiveFetchCache)

    assertEquals(map.size(), 0)
  }

  /**
   * Test for calling removeQuery method for not existing query, but adaptiveFetch is set false.
   * Should nothing happen.
   */
  cache.test("removingNotExistingQueryIfAdaptiveFetchFalse") { adaptiveFetchCache =>
    val expectedQuery = "test-query"
    val adaptiveFetch = false

    adaptiveFetchCache.removeQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    val map = getInfoMapVariable(adaptiveFetchCache)

    assertEquals(map.size(), 0)
  }

  /**
   * Test for calling removeQuery method for existing query. The query should be removed from the
   * map inside AdaptiveFetchCache.
   */
  cache.test("removingExistingQuery") { adaptiveFetchCache =>
    val expectedQuery = "test-query"
    val adaptiveFetch = true

    val map = getInfoMapVariable(adaptiveFetchCache)

    val adaptiveFetchCacheEntry = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry.setCounter(1)
    map.put(expectedQuery, adaptiveFetchCacheEntry)

    assertEquals(map.size(), 1)

    adaptiveFetchCache.removeQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    assertEquals(map.size(), 0)
    assert(map.get(expectedQuery) == null)
  }

  /**
   * Test for calling removeQuery method for existing query, but adaptiveFetch is set false. The
   * query shouldn't be removed.
   */
  cache.test("removingExistingQueryIfAdaptiveFetchFalse") { adaptiveFetchCache =>
    val expectedQuery = "test-query"
    val adaptiveFetch = false

    val map = getInfoMapVariable(adaptiveFetchCache)

    val adaptiveFetchCacheEntry = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry.setCounter(1)
    map.put(expectedQuery, adaptiveFetchCacheEntry)

    assertEquals(map.size(), 1)

    adaptiveFetchCache.removeQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    assertEquals(map.size(), 1)
    assert(map.get(expectedQuery) != null)
    assertEquals(map.get(expectedQuery).getCounter(), 1)
  }

  /**
   * Test for calling removeQuery method for existing query with counter set to 2. After call, query
   * shouldn't be removed, but counter set to 1. After next call, query should be removed.
   */
  cache.test("removingExistingQueryWithLargeCounter") { adaptiveFetchCache =>
    val expectedQuery = "test-query"
    val adaptiveFetch = true

    val map = getInfoMapVariable(adaptiveFetchCache)

    val adaptiveFetchCacheEntry = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry.setCounter(2)
    map.put(expectedQuery, adaptiveFetchCacheEntry)

    adaptiveFetchCache.removeQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    assertEquals(map.size(), 1)
    assert(map.get(expectedQuery) != null)
    assertEquals(map.get(expectedQuery).getCounter(), 1)

    adaptiveFetchCache.removeQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    assertEquals(map.size(), 0)
    assert(map.get(expectedQuery) == null)
  }

  /**
   * Test for calling removeQuery method for existing query with counter set to 2, but with
   * adaptiveFetch set false. After both calls query should be removed and counter shouldn't
   * change.
   */
  cache.test("removingExistingQueryWithLargeCounterIfAdaptiveFetchFalse") { adaptiveFetchCache =>
    val expectedQuery = "test-query"
    val adaptiveFetch = false

    val map = getInfoMapVariable(adaptiveFetchCache)

    val adaptiveFetchCacheEntry = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry.setCounter(2)
    map.put(expectedQuery, adaptiveFetchCacheEntry)

    adaptiveFetchCache.removeQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    assertEquals(map.size(), 1)
    assert(map.get(expectedQuery) != null)
    assertEquals(map.get(expectedQuery).getCounter(), 2)

    adaptiveFetchCache.removeQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    assertEquals(map.size(), 1)
    assert(map.get(expectedQuery) != null)
    assertEquals(map.get(expectedQuery).getCounter(), 2)
  }

  /**
   * Test for calling removeQuery method for existing query with more queries put in the map. Only
   * query used in method call should be removed, other shouldn't change.
   */
  cache.test("removingExistingQueryWithMoreQueriesCached") { adaptiveFetchCache =>
    val expectedQuery = "test-query-1"
    val expectedQuery2 = "test-query-2"
    val expectedQuery3 = "test-query-3"
    val adaptiveFetch = true

    val map = getInfoMapVariable(adaptiveFetchCache)

    val expectedCounter1 = 1
    val expectedCounter2 = 37
    val expectedCounter3 = 14

    val adaptiveFetchCacheEntry1 = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry1.setCounter(expectedCounter1)
    map.put(expectedQuery, adaptiveFetchCacheEntry1)

    val adaptiveFetchCacheEntry2 = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry2.setCounter(expectedCounter2)
    map.put(expectedQuery2, adaptiveFetchCacheEntry2)

    val adaptiveFetchCacheEntry3 = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry3.setCounter(expectedCounter3)
    map.put(expectedQuery3, adaptiveFetchCacheEntry3)

    adaptiveFetchCache.removeQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    val resultInfo1 = map.get(expectedQuery)
    val resultInfo2 = map.get(expectedQuery2)
    val resultInfo3 = map.get(expectedQuery3)

    assertEquals(map.size(), 2)
    assert(resultInfo1 == null)
    assert(resultInfo2 != null)
    assertEquals(resultInfo2, adaptiveFetchCacheEntry2)
    assertEquals(resultInfo2.getCounter(), expectedCounter2)
    assert(resultInfo3 != null)
    assertEquals(resultInfo3, adaptiveFetchCacheEntry3)
    assertEquals(resultInfo3.getCounter(), expectedCounter3)
  }

  /**
   * Test for calling removeQuery method for existing query with more queries put in the map, but
   * adaptiveFetch is set false. Queries shouldn't change
   */
  cache.test("removingExistingQueryWithMoreQueriesCachedIfAdaptiveFetchFalse") { adaptiveFetchCache =>
    val expectedQuery = "test-query-1"
    val expectedQuery2 = "test-query-2"
    val expectedQuery3 = "test-query-3"
    val adaptiveFetch = false

    val map = getInfoMapVariable(adaptiveFetchCache)

    val expectedCounter1 = 1
    val expectedCounter2 = 37
    val expectedCounter3 = 14

    val adaptiveFetchCacheEntry1 = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry1.setCounter(expectedCounter1)
    map.put(expectedQuery, adaptiveFetchCacheEntry1)

    val adaptiveFetchCacheEntry2 = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry2.setCounter(expectedCounter2)
    map.put(expectedQuery2, adaptiveFetchCacheEntry2)

    val adaptiveFetchCacheEntry3 = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry3.setCounter(expectedCounter3)
    map.put(expectedQuery3, adaptiveFetchCacheEntry3)

    adaptiveFetchCache.removeQuery(adaptiveFetch, new MockUpQuery(expectedQuery))

    val resultInfo1 = map.get(expectedQuery)
    val resultInfo2 = map.get(expectedQuery2)
    val resultInfo3 = map.get(expectedQuery3)

    assertEquals(map.size(), 3)
    assert(resultInfo1 != null)
    assertEquals(resultInfo1, adaptiveFetchCacheEntry1)
    assertEquals(resultInfo1.getCounter(), expectedCounter1)
    assert(resultInfo2 != null)
    assertEquals(resultInfo2, adaptiveFetchCacheEntry2)
    assertEquals(resultInfo2.getCounter(), expectedCounter2)
    assert(resultInfo3 != null)
    assertEquals(resultInfo3, adaptiveFetchCacheEntry3)
    assertEquals(resultInfo3.getCounter(), expectedCounter3)
  }

  /**
   * Test for calling setAdaptiveFetch method with true value.
   */
  cache.test("settingAdaptiveFetchAsTrue") { adaptiveFetchCache =>
    val expectedAdaptiveFetch = true

    adaptiveFetchCache.setAdaptiveFetch(expectedAdaptiveFetch)

    val resultAdaptiveFetch = getAdaptiveFetchVariable(adaptiveFetchCache)

    assertEquals(resultAdaptiveFetch, expectedAdaptiveFetch)
  }

  /**
   * Test for calling setAdaptiveFetch method with false value.
   */
  cache.test("settingAdaptiveFetchAsFalse") { adaptiveFetchCache =>
    val expectedAdaptiveFetch = false

    adaptiveFetchCache.setAdaptiveFetch(expectedAdaptiveFetch)

    val resultAdaptiveFetch = getAdaptiveFetchVariable(adaptiveFetchCache)

    assertEquals(resultAdaptiveFetch, expectedAdaptiveFetch)
  }

  /**
   * Test for calling updateQueryFetchSize method. Method should update a value for a query.
   */
  cache.test("updatingAdaptiveFetchSize") { adaptiveFetchCache =>
    val expectedQuery = "test-query-1"
    val adaptiveFetch = true

    val map = getInfoMapVariable(adaptiveFetchCache)

    val rowSize = 33
    val startSize = size / rowSize - 15

    val adaptiveFetchCacheEntry = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry.setSize(startSize)
    map.put(expectedQuery, adaptiveFetchCacheEntry)

    adaptiveFetchCache
      .updateQueryFetchSize(adaptiveFetch, new MockUpQuery(expectedQuery), rowSize)

    val resultInfo = map.get(expectedQuery)

    assert(resultInfo != null)
    assertEquals(resultInfo.getSize(), size / rowSize)
  }

  /**
   * Test for calling updateQueryFetchSize method, but adaptiveFetch is set false. Method shouldn't
   * update any values.
   */
  cache.test("updatingAdaptiveFetchSizeIfAdaptiveFetchFalse") { adaptiveFetchCache =>
    val expectedQuery = "test-query-1"
    val adaptiveFetch = false

    val map = getInfoMapVariable(adaptiveFetchCache)

    val rowSize = 33
    val startSize = size / rowSize - 15

    val adaptiveFetchCacheEntry = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry.setSize(startSize)
    map.put(expectedQuery, adaptiveFetchCacheEntry)

    adaptiveFetchCache
      .updateQueryFetchSize(adaptiveFetch, new MockUpQuery(expectedQuery), rowSize)

    val resultInfo = map.get(expectedQuery)

    assert(resultInfo != null)
    assertEquals(resultInfo.getSize(), startSize)
  }

  /**
   * Test for calling updateQueryFetchSize method for not existing query. Method shouldn't update
   * any values.
   */
  cache.test("updatingAdaptiveFetchSizeForNotExistingQuery") { adaptiveFetchCache =>
    val expectedQuery = "test-query-1"
    val expectedQuery2 = "test-query-2"
    val adaptiveFetch = true

    val map = getInfoMapVariable(adaptiveFetchCache)

    val rowSize = 33
    val startSize = size / rowSize - 15

    val adaptiveFetchCacheEntry = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry.setSize(startSize)
    map.put(expectedQuery2, adaptiveFetchCacheEntry)

    adaptiveFetchCache
      .updateQueryFetchSize(adaptiveFetch, new MockUpQuery(expectedQuery), rowSize)

    val resultInfo = map.get(expectedQuery)
    val resultInfo2 = map.get(expectedQuery2)

    assert(resultInfo == null)
    assert(resultInfo2 != null)
    assertEquals(resultInfo2, adaptiveFetchCacheEntry)
    assertEquals(resultInfo2.getSize(), startSize)
    assertEquals(map.size(), 1)
  }

  /**
   * Test for calling updateQueryFetchSize method for not existing query, but adaptiveFetch is set
   * false. Method shouldn't update any values.
   */
  cache.test("updatingAdaptiveFetchSizeForNotExistingQueryIfAdaptiveFetchFalse") { adaptiveFetchCache =>
    val expectedQuery = "test-query-1"
    val expectedQuery2 = "test-query-2"
    val adaptiveFetch = false

    val map = getInfoMapVariable(adaptiveFetchCache)

    val rowSize = 33
    val startSize = size / rowSize - 15

    val adaptiveFetchCacheEntry = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry.setSize(startSize)
    map.put(expectedQuery2, adaptiveFetchCacheEntry)

    adaptiveFetchCache
      .updateQueryFetchSize(adaptiveFetch, new MockUpQuery(expectedQuery), rowSize)

    val resultInfo = map.get(expectedQuery)
    val resultInfo2 = map.get(expectedQuery2)

    assert(resultInfo == null)
    assert(resultInfo2 != null)
    assertEquals(resultInfo2, adaptiveFetchCacheEntry)
    assertEquals(resultInfo2.getSize(), startSize)
    assertEquals(map.size(), 1)
  }

  /**
   * Test for calling updateQueryFetchSize method in a situation when there are more queries saved
   * in a map. The method should only change value for query used in a call.
   */
  cache.test("updatingAdaptiveFetchSizeWithMoreQueriesInMap") { adaptiveFetchCache =>
    val expectedQuery = "test-query-1"
    val expectedQuery2 = "test-query-2"
    val adaptiveFetch = true

    val map = getInfoMapVariable(adaptiveFetchCache)

    val rowSize = 33
    val startSize = size / rowSize - 15

    val adaptiveFetchCacheEntry = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry.setSize(startSize)
    map.put(expectedQuery, adaptiveFetchCacheEntry)

    val adaptiveFetchCacheEntry2 = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry2.setSize(startSize)
    map.put(expectedQuery2, adaptiveFetchCacheEntry2)

    adaptiveFetchCache
      .updateQueryFetchSize(adaptiveFetch, new MockUpQuery(expectedQuery), rowSize)

    val resultInfo = map.get(expectedQuery)
    val resultInfo2 = map.get(expectedQuery2)

    assert(resultInfo != null)
    assertEquals(resultInfo, adaptiveFetchCacheEntry)
    assertEquals(resultInfo.getSize(), size / rowSize)
    assert(resultInfo2 != null)
    assertEquals(resultInfo2, adaptiveFetchCacheEntry2)
    assertEquals(resultInfo2.getSize(), startSize)
    assertEquals(map.size(), 2)
  }

  /**
   * Test for calling updateQueryFetchSize method in a situation when there are more queries saved
   * in a map, but adaptiveFetch is set false. The method shouldn't change any values.
   */
  cache.test("updatingAdaptiveFetchSizeWithMoreQueriesInMapIfAdaptiveFetchFalse") { adaptiveFetchCache =>
    val expectedQuery = "test-query-1"
    val expectedQuery2 = "test-query-2"
    val adaptiveFetch = false

    val map = getInfoMapVariable(adaptiveFetchCache)

    val rowSize = 33
    val startSize = size / rowSize - 15

    val adaptiveFetchCacheEntry = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry.setSize(startSize)
    map.put(expectedQuery, adaptiveFetchCacheEntry)

    val adaptiveFetchCacheEntry2 = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry2.setSize(startSize)
    map.put(expectedQuery2, adaptiveFetchCacheEntry2)

    adaptiveFetchCache
      .updateQueryFetchSize(adaptiveFetch, new MockUpQuery(expectedQuery), rowSize)

    val resultInfo = map.get(expectedQuery)
    val resultInfo2 = map.get(expectedQuery2)

    assert(resultInfo != null)
    assertEquals(resultInfo, adaptiveFetchCacheEntry)
    assertEquals(resultInfo.getSize(), startSize)
    assert(resultInfo2 != null)
    assertEquals(resultInfo2, adaptiveFetchCacheEntry2)
    assertEquals(resultInfo2.getSize(), startSize)
    assertEquals(map.size(), 2)
  }

  /**
   * Test for calling updateQueryFetchSize method with value to make computed value below minimum
   * value. The method should update a query to have value of minimum.
   */
  cache.test("updatingAdaptiveFetchSizeWithMinimumSize") { adaptiveFetchCache =>
    val expectedQuery = "test-query-1"
    val adaptiveFetch = true

    val rowSize = size + 1000
    val startSize = 2
    val expectedSize = 10

    setMinimumSizeVariable(adaptiveFetchCache, expectedSize)

    val map = getInfoMapVariable(adaptiveFetchCache)

    val adaptiveFetchCacheEntry = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry.setSize(startSize)
    map.put(expectedQuery, adaptiveFetchCacheEntry)

    adaptiveFetchCache
      .updateQueryFetchSize(adaptiveFetch, new MockUpQuery(expectedQuery), rowSize)

    val resultInfo = map.get(expectedQuery)

    assert(resultInfo != null)
    assertEquals(resultInfo.getSize(), expectedSize)
  }

  /**
   * Test for calling updateQueryFetchSize method with value to make computed value below minimum
   * value, but adaptiveFetch is set false. The method shouldn't update size for a query.
   */
  cache.test("updatingAdaptiveFetchSizeWithMinimumSizeIfAdaptiveFetchFalse") { adaptiveFetchCache =>
    val expectedQuery = "test-query-1"
    val adaptiveFetch = false

    val rowSize = size + 1000
    val startSize = 2
    val expectedSize = 10

    setMinimumSizeVariable(adaptiveFetchCache, expectedSize)

    val map = getInfoMapVariable(adaptiveFetchCache)

    val adaptiveFetchCacheEntry = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry.setSize(startSize)
    map.put(expectedQuery, adaptiveFetchCacheEntry)

    adaptiveFetchCache
      .updateQueryFetchSize(adaptiveFetch, new MockUpQuery(expectedQuery), rowSize)

    val resultInfo = map.get(expectedQuery)

    assert(resultInfo != null)
    assertEquals(resultInfo.getSize(), startSize)
  }

  /**
   * Test for calling updateQueryFetchSize method with value to make computed value above maximum
   * value. The method should update a query to have value of maximum.
   */
  cache.test("updatingAdaptiveFetchSizeWithMaximumSize") { adaptiveFetchCache =>
    val expectedQuery = "test-query-1"
    val adaptiveFetch = true

    val rowSize = 1
    val startSize = 2
    val expectedSize = size / rowSize - 20

    setMaximumSizeVariable(adaptiveFetchCache, expectedSize)

    val map = getInfoMapVariable(adaptiveFetchCache)

    val adaptiveFetchCacheEntry = new AdaptiveFetchCacheEntry()
    adaptiveFetchCacheEntry.setSize(startSize)
    map.put(expectedQuery, adaptiveFetchCacheEntry)

    adaptiveFetchCache
      .updateQueryFetchSize(adaptiveFetch, new MockUpQuery(expectedQuery), rowSize)

    val resultInfo = map.get(expectedQuery)

    assert(resultInfo != null)
    assertEquals(resultInfo.getSize(), expectedSize)
  }

  /**
   * Test for calling updateQueryFetchSize method with value to make computed value below maximum
   * value, but adaptiveFetch is set false. The method shouldn't update size for a query.
   */
  cache.test("updatingAdaptiveFetchSizeWithMaximumSizeIfAdaptiveFetchFalse") { adaptiveFetchCache =>
    val expectedQuery = "test-query-1"
    val adaptiveFetch = false

    val rowSize = 1
    val startSize = 2
    val expectedSize = size / rowSize - 20

    setMaximumSizeVariable(adaptiveFetchCache, expectedSize)

    val map = getInfoMapVariable(adaptiveFetchCache)

    val adaptiveFetchQueryInfo = new AdaptiveFetchCacheEntry()
    adaptiveFetchQueryInfo.setSize(startSize)
    map.put(expectedQuery, adaptiveFetchQueryInfo)

    adaptiveFetchCache
      .updateQueryFetchSize(adaptiveFetch, new MockUpQuery(expectedQuery), rowSize)

    val resultInfo = map.get(expectedQuery)

    assert(resultInfo != null)
    assertEquals(resultInfo.getSize(), startSize)
  }

  /**
   * Class to mock object with Query interface. As AdaptiveFetchCache is using only
   * getNativeSql method from Query interface, other shouldn't be called.
   */
  private class MockUpQuery(val sql: String) extends Query:

    override def createParameterList(): ParameterList =
      throw new WrongMethodCallException("Method shouldn't be called.")

    override def toString(parameters: ParameterList, context: SqlSerializationContext): String =
      throw new WrongMethodCallException("Method shouldn't be called.")

    override def toString(parameters: ParameterList): String =
      throw new WrongMethodCallException("Method shouldn't be called.")

    override def getNativeSql(): String = this.sql

    override def getSqlCommand(): SqlCommand =
      throw new WrongMethodCallException("Method shouldn't be called.")

    override def close(): Unit =
      throw new WrongMethodCallException("Method shouldn't be called.")

    override def isStatementDescribed(): Boolean =
      throw new WrongMethodCallException("Method shouldn't be called.")

    override def isEmpty(): Boolean =
      throw new WrongMethodCallException("Method shouldn't be called.")

    override def getBatchSize(): Int =
      throw new WrongMethodCallException("Method shouldn't be called.")

    override def getResultSetColumnNameIndexMap(): JMap[String, Integer] =
      throw new WrongMethodCallException("Method shouldn't be called.")

    override def getSubqueries(): Array[Query] =
      throw new WrongMethodCallException("Method shouldn't be called.")

  /**
   * An exception used when method shouldn't be called in MockUpQuery class.
   */
  private class WrongMethodCallException(msg: String) extends RuntimeException(msg)
