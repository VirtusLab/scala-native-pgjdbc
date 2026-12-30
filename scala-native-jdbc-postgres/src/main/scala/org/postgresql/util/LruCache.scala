/*
 * Copyright (c) 2015, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.sql.SQLException
import java.util.{Iterator as JIterator, LinkedHashMap, Map as JMap}

import scala.annotation.targetName
import scala.util.boundary
import scala.util.boundary.break

/** Caches values in simple least-recently-accessed order.
  */
class LruCache[Key <: AnyRef, Value <: CanEstimateSize & AnyRef](
    maxSizeEntries: Int,
    maxSizeBytes: Long,
    accessOrder: Boolean,
    createAction: LruCache.CreateAction[Key, Value] | Null,
    onEvict: LruCache.EvictAction[Value] | Null
) extends Gettable[Key, Value] {

  def this(maxSizeEntries: Int, maxSizeBytes: Long, accessOrder: Boolean) =
    this(maxSizeEntries, maxSizeBytes, accessOrder, null, null)

  private var currentSize: Long = 0L

  private class LimitedMap(initialCapacity: Int, loadFactor: Float, accessOrder: Boolean)
      extends LinkedHashMap[Key, Value](initialCapacity, loadFactor, accessOrder) {

    override protected def removeEldestEntry(eldest: JMap.Entry[Key, Value]): Boolean = boundary {
      // Avoid creating iterators if size constraints not violated
      if (size() <= maxSizeEntries && currentSize <= maxSizeBytes) {
        break(false)
      }

      val it: JIterator[JMap.Entry[Key, Value]] = entrySet().iterator()
      while (it.hasNext()) {
        if (size() <= maxSizeEntries && currentSize <= maxSizeBytes) {
          break(false)
        }

        val entry = it.next()
        evictValue(entry.getValue())
        val valueSize = entry.getValue().getSize()
        if (valueSize > 0) {
          // just in case
          currentSize -= valueSize
        }
        it.remove()
      }
      false
    }
  }

  private val cache: JMap[Key, Value] = new LimitedMap(16, 0.75f, accessOrder)

  private def evictValue(value: Value): Unit = {
    try {
      if (onEvict != null) {
        onEvict.evict(value)
      }
    } catch {
      case _: SQLException => /* ignore */
    }
  }

  /** Returns an entry from the cache.
    *
    * @param key cache key
    * @return entry from cache or null if cache does not contain given key.
    */
  @targetName("gettableGet")
  override def get(key: Key): Value | Null = {
    val cache = this.cache
    cache.synchronized {
      cache.get(key)
    }
  }

  /** Borrows an entry from the cache.
    *
    * @param key cache key
    * @return entry from cache or newly created entry if cache does not contain given key.
    * @throws SQLException if entry creation fails
    */
  @throws[SQLException]
  def borrow(key: Key): Value = {
    val cache = this.cache
    cache.synchronized {
      val value = cache.remove(key)
      if (value == null) {
        if (createAction == null) {
          throw new UnsupportedOperationException("createAction == null, so can't create object")
        }
        createAction.create(key)
      } else {
        currentSize -= value.getSize()
        value
      }
    }
  }

  /** Returns given value to the cache.
    *
    * @param key key
    * @param value value
    */
  def put(key: Key, value: Value): Unit = {
    val cache = this.cache
    cache.synchronized {
      val valueSize = value.getSize()
      if (maxSizeBytes == 0 || maxSizeEntries == 0 || valueSize * 2 > maxSizeBytes) {
        // Just destroy the value if cache is disabled or if entry would consume more than a half of
        // the cache
        evictValue(value)
      } else {
        currentSize += valueSize
        val prev = cache.put(key, value)
        if (prev != null) {
          // This should be a rare case
          currentSize -= prev.getSize()
          if (prev ne value) {
            evictValue(prev)
          }
        }
      }
    }
  }

  /** Puts all the values from the given map into the cache.
    *
    * @param m The map containing entries to put into the cache
    */
  def putAll(m: JMap[Key, Value]): Unit = {
    val cache = this.cache
    cache.synchronized {
      val it = m.entrySet().iterator()
      while (it.hasNext()) {
        val entry = it.next()
        this.put(entry.getKey(), entry.getValue())
      }
    }
  }
}

object LruCache {

  /** Action that is invoked when the entry is removed from the cache.
    *
    * @tparam Value type of the cache entry
    */
  trait EvictAction[Value] {
    @throws[SQLException]
    def evict(value: Value): Unit
  }

  /** When the entry is not present in cache, this create action is used to create one.
    *
    * @tparam Value type of the cache entry
    */
  trait CreateAction[Key, Value] {
    @throws[SQLException]
    def create(key: Key): Value
  }
}
